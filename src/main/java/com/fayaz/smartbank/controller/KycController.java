package com.fayaz.smartbank.controller;
import com.fayaz.smartbank.entity.*;
import com.fayaz.smartbank.service.KycService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.time.LocalDate;
import java.util.List;

@RestController @RequiredArgsConstructor
public class KycController {
    private final KycService kyc;
    @GetMapping("/api/kyc/status") @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<KycService.Status> status(Authentication auth) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(kyc.status(actor(auth)));
    }
    @PostMapping(value="/api/kyc/submit",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<KycService.Status> submit(Authentication auth,HttpServletRequest request,
        @RequestParam String fullName,@RequestParam String phone,@RequestParam LocalDate dateOfBirth,
        @RequestParam String addressLine,@RequestParam String city,@RequestParam String state,@RequestParam String pincode,
        @RequestParam String documentType,@RequestParam boolean consent,@RequestParam("idDocument") MultipartFile idDocument,@RequestParam MultipartFile selfie) {
        if(!consent)throw new IllegalArgumentException("Review and consent are required.");
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(kyc.submit(actor(auth),fullName,phone,dateOfBirth,addressLine,city,state,pincode,documentType,idDocument,selfie,request.getRemoteAddr()));
    }
    @GetMapping({"/api/admin/kyc/queue","/api/admin/kyc/pending","/api/officer/kyc/queue"}) @PreAuthorize("hasRole('BANK_OFFICER')")
    public ResponseEntity<List<KycSubmission>> queue(Authentication auth) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(kyc.queue(actor(auth)));
    }
    @GetMapping({"/api/admin/kyc/submissions/{submissionId}/files/{kind}","/api/officer/kyc/submissions/{submissionId}/files/{kind}"})
    @PreAuthorize("hasRole('BANK_OFFICER')")
    public ResponseEntity<byte[]> view(Authentication auth,HttpServletRequest request,@PathVariable Long submissionId,@PathVariable String kind){
        KycService.DocumentView doc=kyc.view(actor(auth),submissionId,kind,request.getRemoteAddr());
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).contentLength(doc.content().length)
            .cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
            .header("Content-Disposition","inline; filename=\""+doc.fileName()+"\"").body(doc.content());
    }
    @PutMapping({"/api/admin/kyc/{customerId}/verify","/api/officer/customers/{customerId}/kyc/verify"})
    @PreAuthorize("hasRole('BANK_OFFICER')")
    public ResponseEntity<?> approve(Authentication auth,HttpServletRequest request,@PathVariable Long customerId,@RequestBody KycService.Review review){
        var customer=kyc.approve(customerId,actor(auth),review,request.getRemoteAddr());return ResponseEntity.ok(java.util.Map.of("kycStatus",customer.getKycStatus().name()));
    }
    @PutMapping({"/api/admin/kyc/{customerId}/reject","/api/officer/customers/{customerId}/kyc/reject"})
    @PreAuthorize("hasRole('BANK_OFFICER')")
    public ResponseEntity<?> reject(Authentication auth,HttpServletRequest request,@PathVariable Long customerId,@RequestBody KycService.Review review){
        var customer=kyc.reject(customerId,actor(auth),review,request.getRemoteAddr());return ResponseEntity.ok(java.util.Map.of("kycStatus",customer.getKycStatus().name()));
    }
    private User actor(Authentication auth){if(auth==null||!(auth.getPrincipal() instanceof User user))throw new AccessDeniedException("Authentication required.");return user;}
}
