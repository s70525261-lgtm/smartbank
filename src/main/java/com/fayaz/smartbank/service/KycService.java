package com.fayaz.smartbank.service;
import com.fayaz.smartbank.entity.*;
import com.fayaz.smartbank.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class KycService {
    private final CustomerRepository customers;
    private final AccountRepository accounts;
    private final KycSubmissionRepository submissions;
    private final KycDocumentRepository documents;
    private final KycImageValidator images;
    private final KycPdfValidator pdfs;
    private final AuditEventService audit;
    private final KycDocumentCipher cipher;
    @org.springframework.beans.factory.annotation.Autowired private com.fayaz.smartbank.enterprise.BankReviewService bankReviews;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final Set<String> ID_TYPES=Set.of("PASSPORT","DRIVING_LICENCE","VOTER_ID","MASKED_AADHAAR");

    @Transactional(readOnly=true)
    public Status status(User user) {
        Customer c=current(user);
        var s=submissions.findFirstByCustomerIdOrderByIdDesc(c.getId()).orElse(null);
        return new Status(c.getKycStatus(),c.getStatus(),s==null?null:s.getId(),s==null?null:s.getSubmittedAt(),
            s==null?null:s.getRejectionReason(),c.getFullName(),c.getPhone(),c.getDateOfBirth(),c.getAddressLine(),c.getCity(),c.getState(),c.getPincode());
    }

    @Transactional
    public Status submit(User user,String fullName,String phone,LocalDate dob,String address,String city,String state,String pincode,
                         String documentType,MultipartFile id,MultipartFile selfie,String ip) {
        Customer initial=current(user);
        // Read only validated, bounded images before taking the customer row lock.
        if(initial.getKycStatus()==KycStatus.VERIFIED||initial.getKycStatus()==KycStatus.SUBMITTED)
            throw new IllegalStateException("KYC is already submitted or verified.");
        String name=ProfileValidator.fullName(fullName), mobile=ProfileValidator.phone(phone,"Phone number");
        dob=ProfileValidator.dateOfBirth(dob);
        address=required(address,200,"Address");city=required(city,60,"City");state=required(state,60,"State");
        pincode=ProfileValidator.pincode(pincode);if(pincode==null)throw new IllegalArgumentException("PIN code is required.");
        if(!ID_TYPES.contains(documentType))throw new IllegalArgumentException("Choose a supported ID type.");
        byte[] idBytes=pdfs.sanitize(id), selfieBytes=images.sanitize(selfie);
        Customer c=locked(initial.getId());
        entityManager.refresh(c,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if(c.getStatus()==CustomerStatus.BLOCKED||c.getStatus()==CustomerStatus.CLOSED)throw new AccessDeniedException("Customer is not active.");
        if(c.getKycStatus()==KycStatus.VERIFIED||c.getKycStatus()==KycStatus.SUBMITTED)throw new IllegalStateException("KYC is already submitted or verified.");
        if(!mobile.equals(c.getPhone())&&customers.existsByPhone(mobile))throw new IllegalArgumentException("This phone number is already registered.");
        KycSubmission s=submissions.save(KycSubmission.builder().customerId(c.getId()).fullName(name).phone(mobile).dateOfBirth(dob)
            .addressLine(address).city(city).state(state).pincode(pincode).documentType(documentType)
            .status(KycSubmissionStatus.SUBMITTED).submittedAt(LocalDateTime.now()).build());
        documents.save(document(s,"ID",idBytes));documents.save(document(s,"SELFIE",selfieBytes));
        c.setFullName(name);c.setPhone(mobile);c.setPhoneConfirmed(true);c.setDateOfBirth(dob);
        c.setAddressLine(address);c.setCity(city);c.setState(state);c.setPincode(pincode);
        c.setStatus(CustomerStatus.PENDING_KYC);c.setKycStatus(KycStatus.SUBMITTED);
        audit.record(user,"KYC_SUBMITTED",s,ip,null);
        return new Status(c.getKycStatus(),c.getStatus(),s.getId(),s.getSubmittedAt(),null,name,mobile,dob,address,city,state,pincode);
    }

    @Transactional(readOnly=true)
    public List<KycSubmission> queue(User officer) {
        officer(officer);return submissions.findByStatusOrderBySubmittedAtAsc(KycSubmissionStatus.SUBMITTED);
    }
    @Transactional
    public DocumentView view(User officer,Long submissionId,String kind,String ip) {
        officer(officer);
        if(!Set.of("ID","SELFIE").contains(kind))throw new IllegalArgumentException("Invalid document kind.");
        KycSubmission s=submissions.findById(submissionId).orElseThrow(()->new IllegalArgumentException("Submission not found."));
        KycDocument document=documents.findBySubmissionIdAndKind(submissionId,kind).orElseThrow(()->new IllegalArgumentException("Document not found."));
        audit.record(officer,"KYC_FILE_VIEWED",s,ip,kind);
        return new DocumentView(document.getFileName(),cipher.decrypt(document.getContent(),submissionId,kind));
    }
    @Transactional
    public Customer approve(Long customerId,User officer,Review review,String ip) {
        officer(officer);Customer c=locked(customerId);
        if(c.getKycStatus()==KycStatus.VERIFIED)throw new IllegalStateException("KYC already approved.");
        KycSubmission s=pending(c,review==null?null:review.submissionId());
        if(!review.identityMatches()||!review.selfieMatches()||!review.documentValid())
            throw new IllegalArgumentException("Confirm all review checklist items before approving.");
        if(c.getStatus()==CustomerStatus.BLOCKED||c.getStatus()==CustomerStatus.CLOSED)throw new IllegalStateException("Blocked or closed customer cannot be approved.");
        if(!s.getPhone().equals(c.getPhone()) || !s.getFullName().equals(c.getFullName()) || !s.getDateOfBirth().equals(c.getDateOfBirth()))
            throw new IllegalStateException("Submitted details have changed. Reject and request resubmission.");
        if(!bankReviews.review("KYC",s.getId(),officer,true,"Identity, document and selfie checklist confirmed"))return c;
        c.setKycStatus(KycStatus.VERIFIED);c.setStatus(CustomerStatus.ACTIVE);
        // A legacy customer may already have an account. Never duplicate or overwrite it.
        if(accounts.findByCustomerId(c.getId()).isEmpty()) {
            String number;do {number="20"+String.format(Locale.ROOT,"%010d",RANDOM.nextLong(10_000_000_000L));}
            while(accounts.existsByAccountNumber(number));
            accounts.save(Account.builder().customer(c).accountNumber(number).accountType(AccountType.SAVINGS)
                .balance(BigDecimal.ZERO).currency("INR").ifscCode("SBNK0000001").status(AccountStatus.ACTIVE).build());
        }
        s.setStatus(KycSubmissionStatus.APPROVED);s.setReviewedAt(LocalDateTime.now());s.setReviewerId(officer.getId());
        audit.record(officer,"KYC_APPROVED",s,ip,"Identity, document and selfie checklist confirmed");
        return c;
    }
    @Transactional
    public Customer reject(Long customerId,User officer,Review review,String ip) {
        officer(officer);Customer c=locked(customerId);
        KycSubmission s=pending(c,review==null?null:review.submissionId());
        String reason=required(review.reason(),500,"Rejection reason");
        if(!bankReviews.review("KYC",s.getId(),officer,false,reason))return c;
        s.setStatus(KycSubmissionStatus.REJECTED);s.setRejectionReason(reason);s.setReviewedAt(LocalDateTime.now());s.setReviewerId(officer.getId());
        c.setKycStatus(KycStatus.REJECTED);
        if(c.getStatus()!=CustomerStatus.BLOCKED&&c.getStatus()!=CustomerStatus.CLOSED)c.setStatus(CustomerStatus.PENDING_KYC);
        audit.record(officer,"KYC_REJECTED",s,ip,reason);
        return c;
    }

    private Customer current(User u) {
        if(u==null||u.getRole()!=Role.CUSTOMER||u.getStatus()!=UserStatus.ACTIVE)throw new AccessDeniedException("Customer access required.");
        return customers.findByUserId(u.getId()).orElseThrow(()->new AccessDeniedException("Customer not found."));
    }
    private void officer(User u){if(u==null||u.getRole()!=Role.BANK_OFFICER||u.getStatus()!=UserStatus.ACTIVE)throw new AccessDeniedException("Officer access required.");}
    private Customer locked(Long id){return customers.findByIdForUpdate(id).orElseThrow(()->new IllegalArgumentException("Customer not found."));}
    private KycSubmission pending(Customer c,Long submissionId){
        KycSubmission s=submissions.findFirstByCustomerIdOrderByIdDesc(c.getId()).orElseThrow(()->new IllegalStateException("No KYC submission to review."));
        if(submissionId==null||!s.getId().equals(submissionId)||s.getStatus()!=KycSubmissionStatus.SUBMITTED||c.getKycStatus()!=KycStatus.SUBMITTED)
            throw new IllegalStateException("This submission is no longer awaiting review. Refresh the queue.");
        return s;
    }
    private static String required(String value,int max,String label){String v=ProfileValidator.optional(value,max,label);if(v==null)throw new IllegalArgumentException(label+" is required.");return v;}
    private KycDocument document(KycSubmission s,String kind,byte[] content){return KycDocument.builder().submissionId(s.getId()).kind(kind).fileName(UUID.randomUUID()+".jpg").content(cipher.encrypt(content,s.getId(),kind)).build();}
    public record DocumentView(String fileName,byte[] content){}
    public record Review(Long submissionId,boolean identityMatches,boolean documentValid,boolean selfieMatches,String reason){}
    public record Status(KycStatus kycStatus,CustomerStatus customerStatus,Long submissionId,LocalDateTime submittedAt,String rejectionReason,
        String fullName,String phone,LocalDate dateOfBirth,String addressLine,String city,String state,String pincode){}
}
