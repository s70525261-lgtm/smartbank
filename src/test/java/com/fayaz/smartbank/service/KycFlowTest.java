package com.fayaz.smartbank.service;

import com.fayaz.smartbank.entity.*;
import com.fayaz.smartbank.repository.*;
import com.fayaz.smartbank.dto.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.MediaType;
import org.mockito.ArgumentCaptor;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class KycFlowTest {
    @Autowired AuthService auth;
    @Autowired KycService kyc;
    @Autowired UserRepository users;
    @Autowired CustomerRepository customers;
    @Autowired AccountRepository accounts;
    @Autowired KycDocumentRepository documents;
    @Autowired AuditEventRepository audits;
    @Autowired BeneficiaryService beneficiaries;
    @Autowired TransactionService transfers;
    @Autowired MockMvc mvc;
    @Autowired com.fayaz.smartbank.security.JwtService jwt;
    @MockitoBean MailService mail;

    private MockMultipartFile image(String name) throws Exception {
        var out=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(128,128,BufferedImage.TYPE_INT_RGB),"png",out);
        // The server trusts the actual format, not the filename or claimed MIME type.
        return new MockMultipartFile(name,"untrusted-name.png","image/png",out.toByteArray());
    }
    private MockMultipartFile pdf() throws Exception {
        try (var document = new org.apache.pdfbox.pdmodel.PDDocument(); var output = new ByteArrayOutputStream()) {
            document.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            document.save(output);
            return new MockMultipartFile("idDocument","synthetic.pdf","application/pdf",output.toByteArray());
        }
    }
    private User register(String suffix) {
        String email=suffix+"@gmail.com";
        auth.register("kyc_"+suffix,email,"DemoPass123",null,null,null);
        var body=ArgumentCaptor.forClass(String.class);
        verify(mail).send(eq(email),eq("SmartBank Email Verification"),body.capture());
        String otp=java.util.regex.Pattern.compile("code is: ([0-9]{6})").matcher(body.getValue()).results().findFirst().orElseThrow().group(1);
        var response=auth.verifyRegistration(email,otp);
        assertNotNull(response.token());
        return users.findByUsername("kyc_"+suffix).orElseThrow();
    }
    private String authHeader(User user) {return "Bearer "+jwt.generateToken(user.getUsername(),user.getRole().name());}
    private org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder submission(String phone) throws Exception {
        return multipart("/api/kyc/submit").file(pdf()).file(image("selfie"))
            .param("fullName","Synthetic Test Customer").param("phone",phone).param("dateOfBirth","1995-01-01")
            .param("addressLine","Synthetic address").param("city","Chennai").param("state","Tamil Nadu").param("pincode","600001")
            .param("documentType","PASSPORT").param("consent","true");
    }
    private String randomPhone(){return "8"+String.format("%09d",new java.security.SecureRandom().nextInt(1_000_000_000));}


    @Autowired com.fayaz.smartbank.enterprise.TenantDirectory tenants;
    @Autowired org.springframework.jdbc.core.JdbcTemplate db;
    @Test void institutionRegistrationAndSeparateOfficerReview() throws Exception {
        String suffix=UUID.randomUUID().toString().substring(0,8),email=suffix+"@gmail.com",username="tenant_"+suffix;
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("{\"username\":\""+username+"\",\"email\":\""+email+"\",\"password\":\"DemoPass123\",\"institution\":\"REGIONAL\"}")).andExpect(status().isOk());
        var body=ArgumentCaptor.forClass(String.class);
        verify(mail).send(eq(email),eq("SmartBank Email Verification"),body.capture());
        String otp=java.util.regex.Pattern.compile("code is: ([0-9]{6})").matcher(body.getValue()).results().findFirst().orElseThrow().group(1);
        mvc.perform(post("/api/auth/verify-registration").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\""+email+"\",\"otp\":\""+otp+"\"}")).andExpect(status().isOk());
        User customer=users.findByUsername(username).orElseThrow();
        var own=com.fayaz.smartbank.enterprise.TenantContext.within("REGIONAL",()->customers.findByUserId(customer.getId()).orElseThrow());
        assertTrue(customers.findById(own.getId()).isEmpty(),"Default institution must not find regional customer by primary key");
        assertTrue(com.fayaz.smartbank.enterprise.TenantContext.within("DIGITAL",()->customers.findById(own.getId()).isEmpty()));
        User first=users.save(User.builder().username("maker_"+suffix).email("maker_"+suffix+"@example.invalid").password("synthetic").role(Role.BANK_OFFICER).status(UserStatus.ACTIVE).build());
        User second=users.save(User.builder().username("checker_"+suffix).email("checker_"+suffix+"@example.invalid").password("synthetic").role(Role.BANK_OFFICER).status(UserStatus.ACTIVE).build());
        User outside=users.save(User.builder().username("outside_"+suffix).email("outside_"+suffix+"@example.invalid").password("synthetic").role(Role.BANK_OFFICER).status(UserStatus.ACTIVE).build());
        tenants.enroll(first.getId(),"REGIONAL");tenants.enroll(second.getId(),"REGIONAL");tenants.enroll(outside.getId(),"DIGITAL");
        String maker="Bearer "+jwt.generateMfaToken(first.getUsername(),"BANK_OFFICER"), checker="Bearer "+jwt.generateMfaToken(second.getUsername(),"BANK_OFFICER"), other="Bearer "+jwt.generateMfaToken(outside.getUsername(),"BANK_OFFICER");
        mvc.perform(submission(randomPhone()).header("Authorization",authHeader(customer))).andExpect(status().isCreated());
        long submission=com.fayaz.smartbank.enterprise.TenantContext.within("REGIONAL",()->kyc.status(customer).submissionId());
        mvc.perform(get("/api/admin/kyc/submissions/"+submission+"/files/ID").header("Authorization",other)).andExpect(status().is4xxClientError());
        String checklist="{\"submissionId\":"+submission+",\"identityMatches\":true,\"documentValid\":true,\"selfieMatches\":true}";
        String endpoint="/api/admin/kyc/"+own.getId()+"/verify";
        mvc.perform(put(endpoint).header("Authorization",maker).contentType(MediaType.APPLICATION_JSON).content(checklist)).andExpect(status().isOk()).andExpect(jsonPath("$.kycStatus").value("SUBMITTED"));
        mvc.perform(put(endpoint).header("Authorization",maker).contentType(MediaType.APPLICATION_JSON).content(checklist)).andExpect(status().isForbidden());
        mvc.perform(put(endpoint).header("Authorization",other).contentType(MediaType.APPLICATION_JSON).content(checklist)).andExpect(status().is4xxClientError());
        mvc.perform(put(endpoint).header("Authorization",checker).contentType(MediaType.APPLICATION_JSON).content(checklist)).andExpect(status().isOk()).andExpect(jsonPath("$.kycStatus").value("VERIFIED"));
        var regionalAccounts=com.fayaz.smartbank.enterprise.TenantContext.within("REGIONAL",()->accounts.findByCustomerId(own.getId()));
        assertEquals(1,regionalAccounts.size());
        assertTrue(accounts.findById(regionalAccounts.getFirst().getId()).isEmpty());
        mvc.perform(get("/api/officer/customers/"+own.getId()+"/accounts").header("Authorization",other)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        User recipient=users.save(User.builder().username("payee_"+suffix).email("payee_"+suffix+"@example.invalid").password("synthetic").role(Role.CUSTOMER).status(UserStatus.ACTIVE).build());
        tenants.enroll(recipient.getId(),"REGIONAL");

        var recipientAccount=com.fayaz.smartbank.enterprise.TenantContext.within("REGIONAL",()->{
            Customer payee=customers.save(Customer.builder().user(recipient).customerNumber("SYN-"+suffix).fullName("Synthetic recipient").status(CustomerStatus.ACTIVE).kycStatus(KycStatus.VERIFIED).build());
            return accounts.save(Account.builder().customer(payee).accountNumber("99"+randomPhone()).accountType(AccountType.SAVINGS).balance(BigDecimal.ZERO).currency("INR").ifscCode("SBNK0000001").status(AccountStatus.ACTIVE).build());
        });
        Account source=regionalAccounts.getFirst();
        var tx=com.fayaz.smartbank.enterprise.TenantContext.within("REGIONAL",()->{
            transfers.deposit(source.getId(),new BigDecimal("1000"),"Synthetic funding");
            Beneficiary payee=beneficiaries.addBeneficiary(own.getId(),new BeneficiaryRequest("Synthetic recipient",recipientAccount.getAccountNumber(),"Sample Bank","SBNK0000001"));
            var result=transfers.transfer(new TransferRequest(source.getId(),payee.getId(),new BigDecimal("100"),"urgent KYC update","regional-device"),customer);
            return transfers.getByReference(result.transactionReference());
        });
        assertTrue(java.util.Set.of(TransactionStatus.PENDING,TransactionStatus.BLOCKED).contains(tx.getStatus()));
        assertNotNull(tx.getPolicyVersion());
        String approveTransfer="/api/officer/transactions/"+tx.getId()+"/approve";
        String reason="{\"reason\":\"Synthetic verified support review\"}";
        mvc.perform(put(approveTransfer).header("Authorization",maker).contentType(MediaType.APPLICATION_JSON).content(reason)).andExpect(status().isOk());
        assertEquals(tx.getStatus(),com.fayaz.smartbank.enterprise.TenantContext.within("REGIONAL",()->transfers.getTransaction(tx.getId()).getStatus()));
        mvc.perform(put(approveTransfer).header("Authorization",maker).contentType(MediaType.APPLICATION_JSON).content(reason)).andExpect(status().isForbidden());
        mvc.perform(put(approveTransfer).header("Authorization",checker).contentType(MediaType.APPLICATION_JSON).content(reason)).andExpect(status().isOk());
        assertEquals(TransactionStatus.COMPLETED,com.fayaz.smartbank.enterprise.TenantContext.within("REGIONAL",()->transfers.getTransaction(tx.getId()).getStatus()));
        assertEquals(0,new BigDecimal("900").compareTo(com.fayaz.smartbank.enterprise.TenantContext.within("REGIONAL",()->accounts.findById(source.getId()).orElseThrow().getBalance())));
        assertEquals(0,new BigDecimal("100").compareTo(com.fayaz.smartbank.enterprise.TenantContext.within("REGIONAL",()->accounts.findById(recipientAccount.getId()).orElseThrow().getBalance())));
        String reportJson="{\"category\":\"SCAM\",\"description\":\"Synthetic customer reported a suspicious transaction\",\"transactionReference\":\""+tx.getTransactionReference()+"\"}";
        mvc.perform(post("/api/fraud-reports").header("Authorization",authHeader(customer)).contentType(MediaType.APPLICATION_JSON).content(reportJson)).andExpect(status().isOk());
        String caseId=db.queryForObject("SELECT c.id FROM sb_case c JOIN fraud_reports f ON f.id=c.fraud_report_id AND f.tenant_code=c.tenant WHERE c.tenant='REGIONAL' AND f.reporter_user_id=?",String.class,customer.getId());
        String casePath="/api/enterprise/cases/"+caseId;
        mvc.perform(get(casePath).header("Authorization",other)).andExpect(status().is4xxClientError());
        mvc.perform(get(casePath).header("Authorization",maker)).andExpect(status().isOk()).andExpect(jsonPath("$.bankingEvidence[0].status").value("COMPLETED"));
        mvc.perform(patch(casePath).header("Authorization",maker).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INVESTIGATING\",\"priority\":\"HIGH\",\"assignMe\":true,\"note\":\"Synthetic investigation evidence\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/fraud-reports/mine").header("Authorization",authHeader(customer))).andExpect(status().isOk()).andExpect(jsonPath("$[0].status").value("INVESTIGATING")).andExpect(jsonPath("$[0].officerNotes").doesNotExist());
        assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM customer_notifications WHERE tenant_code='REGIONAL' AND customer_id=? AND title='Fraud report updated'",Integer.class,own.getId()));


    }
    @Test void fullRegistrationToOfficerApprovalAndTransfer() throws Exception {
        User user=register(UUID.randomUUID().toString().substring(0,8));
        Customer customer=customers.findByUserId(user.getId()).orElseThrow();
        User officer=users.findByUsername("officer").orElseThrow();
        String customerAuth=authHeader(user),officerAuth=authHeader(officer);
        assertEquals(CustomerStatus.PENDING_KYC,customer.getStatus());
        assertEquals(KycStatus.PENDING,customer.getKycStatus());
        assertNull(customer.getFullName());assertNull(customer.getPhone());assertNull(customer.getDateOfBirth());
        assertTrue(accounts.findByCustomerId(customer.getId()).isEmpty());
        mvc.perform(get("/api/accounts/customer/"+customer.getId()).header("Authorization",customerAuth)).andExpect(status().isForbidden());
        mvc.perform(post("/api/transactions/transfer").header("Authorization",customerAuth).contentType(MediaType.APPLICATION_JSON).content("{\"sourceAccountId\":1,\"beneficiaryId\":1,\"amount\":100,\"description\":\"test\",\"deviceIdentifier\":\"synthetic-test\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/beneficiaries/customer/"+customer.getId()).header("Authorization",customerAuth)).andExpect(status().isForbidden());
        assertThrows(AccessDeniedException.class,()->beneficiaries.addBeneficiary(customer.getId(),new BeneficiaryRequest("Sample Payee","9876543210","Sample Bank","SBNK0000001")));
        // Officer cannot approve without a submitted document pair.
        mvc.perform(put("/api/admin/kyc/"+customer.getId()+"/verify").header("Authorization",officerAuth).contentType(MediaType.APPLICATION_JSON).content("{\"submissionId\":1,\"identityMatches\":true,\"documentValid\":true,\"selfieMatches\":true}")).andExpect(status().isConflict());
        mvc.perform(submission(randomPhone()).header("Authorization",customerAuth)).andExpect(status().isCreated()).andExpect(jsonPath("$.kycStatus").value("SUBMITTED"));
        var status=kyc.status(user);long id=status.submissionId();
        assertTrue(accounts.findByCustomerId(customer.getId()).isEmpty());
        mvc.perform(submission(randomPhone()).header("Authorization",customerAuth)).andExpect(status().isConflict());
        mvc.perform(get("/api/admin/kyc/queue").header("Authorization",customerAuth)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/kyc/submissions/"+id+"/files/ID").header("Authorization",customerAuth)).andExpect(status().isForbidden());
        mvc.perform(get("/api/kyc/status").header("Authorization",officerAuth)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/kyc/queue").header("Authorization",officerAuth)).andExpect(status().isOk());
        mvc.perform(get("/api/admin/kyc/submissions/"+id+"/files/ID").header("Authorization",officerAuth)).andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_JPEG)).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/admin/kyc/submissions/"+id+"/files/SELFIE").header("Authorization",officerAuth)).andExpect(status().isOk());
        assertFalse(java.util.Arrays.equals(kyc.view(officer,id,"ID","127.0.0.1").content(),documents.findBySubmissionIdAndKind(id,"ID").orElseThrow().getContent()));
        String decision="{\"submissionId\":"+id+",\"identityMatches\":true,\"documentValid\":true,\"selfieMatches\":true}";
        mvc.perform(put("/api/admin/kyc/"+customer.getId()+"/verify").header("Authorization",customerAuth).contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/kyc/"+customer.getId()+"/verify").header("Authorization",officerAuth).contentType(MediaType.APPLICATION_JSON).content("{\"submissionId\":"+id+"}")).andExpect(status().isBadRequest());
        // Two concurrent approvals: exactly one account is created.
        var review=new KycService.Review(id,true,true,true,null);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var start=new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<Boolean> task=()->{start.await();try{kyc.approve(customer.getId(),officer,review,"127.0.0.1");return true;}catch(IllegalStateException e){return false;}};
            var a=pool.submit(task);var b=pool.submit(task);start.countDown();assertNotEquals(a.get(),b.get());
        }
        assertEquals(KycStatus.VERIFIED,kyc.status(user).kycStatus());assertEquals(CustomerStatus.ACTIVE,kyc.status(user).customerStatus());
        assertEquals(1,accounts.findByCustomerId(customer.getId()).size());
        mvc.perform(put("/api/officer/customers/"+customer.getId()+"/kyc/verify").header("Authorization",officerAuth).contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isConflict());
        Account account=accounts.findByCustomerId(customer.getId()).getFirst();
        mvc.perform(get("/api/accounts/customer/"+customer.getId()).header("Authorization",customerAuth)).andExpect(status().isOk());
        transfers.deposit(account.getId(),new BigDecimal("1000.00"),"Synthetic deposit");
        Beneficiary beneficiary=beneficiaries.addBeneficiary(customer.getId(),new BeneficiaryRequest("Synthetic Payee","987654321012","Sample Bank","SBNK0000001"));
        var held=transfers.transfer(new TransferRequest(account.getId(),beneficiary.getId(),new BigDecimal("100.00"),"Synthetic transfer","kyc-test-device"),user);
        assertEquals("PENDING_VERIFICATION",held.status());
        transfers.requestTransferOtp(held.transactionReference(),user);
        var body=ArgumentCaptor.forClass(String.class);verify(mail).send(eq(user.getEmail()),eq("SmartBank transfer verification"),body.capture());
        String otp=body.getValue().split("\\n")[0].substring("Code: ".length());
        assertEquals("COMPLETED",transfers.confirmTransfer(held.transactionReference(),otp,user).status());
        assertEquals(new BigDecimal("900.00"),accounts.findById(account.getId()).orElseThrow().getBalance());
        assertTrue(audits.findBySubmissionIdOrderByOccurredAtAsc(id).stream().map(AuditEvent::getAction).toList().containsAll(java.util.List.of("KYC_SUBMITTED","KYC_FILE_VIEWED","KYC_APPROVED")));
    }

    @Test void rejectionRequiresReasonAndAllowsResubmission() throws Exception {
        User user=register(UUID.randomUUID().toString().substring(0,8));
        Customer c=customers.findByUserId(user.getId()).orElseThrow();
        User officer=users.findByUsername("officer").orElseThrow();
        mvc.perform(submission(randomPhone()).header("Authorization",authHeader(user))).andExpect(status().isCreated());
        long id=kyc.status(user).submissionId();
        assertThrows(IllegalArgumentException.class,()->kyc.reject(c.getId(),officer,new KycService.Review(id,false,false,false," "),"127.0.0.1"));
        kyc.reject(c.getId(),officer,new KycService.Review(id,false,false,false,"Image unclear"),"127.0.0.1");
        assertEquals(KycStatus.REJECTED,kyc.status(user).kycStatus());assertEquals("Image unclear",kyc.status(user).rejectionReason());
        assertTrue(accounts.findByCustomerId(c.getId()).isEmpty());
        assertTrue(audits.findBySubmissionIdOrderByOccurredAtAsc(id).stream().anyMatch(a->a.getAction().equals("KYC_REJECTED")));
        mvc.perform(submission(randomPhone()).header("Authorization",authHeader(user))).andExpect(status().isCreated());
        assertNotEquals(id,kyc.status(user).submissionId());
        assertThrows(IllegalStateException.class,()->kyc.approve(c.getId(),officer,new KycService.Review(id,true,true,true,null),"127.0.0.1"));
    }
    @Test void pdfContentAndSizeValidation() throws Exception {
        var validator = new KycPdfValidator();
        assertThrows(IllegalArgumentException.class, () -> validator.sanitize(image("idDocument")));
        assertThrows(IllegalArgumentException.class, () -> validator.sanitize(new MockMultipartFile("idDocument","fake.pdf","application/pdf","%PDF-malformed".getBytes())));
        assertThrows(IllegalArgumentException.class, () -> validator.sanitize(new MockMultipartFile("idDocument","large.pdf","application/pdf",new byte[KycPdfValidator.MAX_BYTES])));
        byte[] flattened = validator.sanitize(pdf());
        assertEquals((byte)0xff,flattened[0]);assertEquals((byte)0xd8,flattened[1]);
        try (var document = new org.apache.pdfbox.pdmodel.PDDocument(); var output = new ByteArrayOutputStream()) {
            for(int i=0;i<3;i++) document.addPage(new org.apache.pdfbox.pdmodel.PDPage());
            document.save(output);
            assertThrows(IllegalArgumentException.class, () -> validator.sanitize(new MockMultipartFile("idDocument","too-many.pdf","application/pdf",output.toByteArray())));
        }
    }
    @Test void contentValidationAndEncryption() throws Exception {
        KycImageValidator v=new KycImageValidator();
        assertThrows(IllegalArgumentException.class,()->v.sanitize(new MockMultipartFile("id","fake.jpg","image/jpeg","<script>alert(1)</script>".getBytes())));
        assertThrows(IllegalArgumentException.class,()->v.sanitize(new MockMultipartFile("id","big.png","image/png",new byte[KycImageValidator.MAX_BYTES+1])));
        byte[] clean=v.sanitize(image("id"));assertEquals((byte)0xff,clean[0]);assertEquals((byte)0xd8,clean[1]);
        var encrypted=new KycDocumentCipher("synthetic-long-test-key-32-characters");
        byte[] ciphertext=encrypted.encrypt(clean,1L,"ID");
        assertArrayEquals(clean,encrypted.decrypt(ciphertext,1L,"ID"));
        assertThrows(IllegalStateException.class,()->encrypted.decrypt(ciphertext,2L,"ID"));
    }
}
