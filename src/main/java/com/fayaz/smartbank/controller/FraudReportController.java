package com.fayaz.smartbank.controller;

import com.fayaz.smartbank.entity.FraudReport;
import com.fayaz.smartbank.entity.FraudReportMessage;
import com.fayaz.smartbank.entity.Role;
import com.fayaz.smartbank.entity.User;
import com.fayaz.smartbank.repository.FraudReportMessageRepository;
import com.fayaz.smartbank.repository.FraudReportRepository;
import com.fayaz.smartbank.repository.UserRepository;
import com.fayaz.smartbank.service.AssistantService;
import com.fayaz.smartbank.service.MailService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Customers report suspected fraud; bank officers review and manage the cases. */
@RestController
@RequestMapping("/api/fraud-reports")
@RequiredArgsConstructor
public class FraudReportController {

    private static final Logger log = LoggerFactory.getLogger(FraudReportController.class);

    static final Set<String> CATEGORIES = Set.of(
            "UNAUTHORIZED_TRANSACTION", "PHISHING", "SCAM", "ACCOUNT_TAKEOVER", "LOST_DEVICE", "OTHER");
    static final Set<String> STATUSES = Set.of("OPEN", "INVESTIGATING", "RESOLVED", "REJECTED");

    private final FraudReportRepository repository;
    private final FraudReportMessageRepository messageRepository;
    private final UserRepository userRepository;
    private final MailService mailService;
    private final AssistantService assistantService;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private com.fayaz.smartbank.repository.TransactionRepository transactions;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private com.fayaz.smartbank.enterprise.EnterpriseOperations operations;

    @PostMapping
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<FraudReport> create(@RequestBody Map<String, String> body, Authentication authentication) {
        User user = currentUser(authentication);
        if(user.getRole()!=Role.CUSTOMER)throw new AccessDeniedException("Customers only");
        String category = body.getOrDefault("category", "OTHER").trim().toUpperCase();
        if (!CATEGORIES.contains(category)) {
            throw new IllegalArgumentException("Unknown report category.");
        }
        String description = body.getOrDefault("description", "").trim();
        if (description.length() < 10 || description.length() > 2000) {
            throw new IllegalArgumentException("Please describe what happened (10-2000 characters).");
        }
        String reference = body.getOrDefault("transactionReference", "").trim();
        if (reference.length() > 60) {
            throw new IllegalArgumentException("Transaction reference is too long.");
        }
        FraudReport saved = repository.save(FraudReport.builder()
                .reporterUserId(user.getId())
                .category(category)
                .transactionReference(reference.isEmpty() ? null : reference)
                .description(description)
                .status("OPEN")
                .build());
        if(operations!=null)operations.registerReport(scope(user),saved);
        if(org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()){
            String tenant=com.fayaz.smartbank.enterprise.TenantContext.current();
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(new org.springframework.transaction.support.TransactionSynchronization(){
                @Override public void afterCommit(){com.fayaz.smartbank.enterprise.TenantContext.run(tenant,()->notifyAsync(user,saved));}
            });
        }else notifyAsync(user,saved);
        return ResponseEntity.ok(saved);
    }

    @GetMapping("/mine")
    public ResponseEntity<List<Map<String, Object>>> mine(Authentication authentication) {
        User customer=currentUser(authentication);if(customer.getRole()!=Role.CUSTOMER)throw new AccessDeniedException("Customers only");
        List<Map<String, Object>> out = new ArrayList<>();
        for (FraudReport r : repository.findByReporterUserIdOrderByCreatedAtDesc(customer.getId())) {
            out.add(toCustomerView(r));
        }
        return ResponseEntity.ok(out);
    }

    @GetMapping("/all")
    public ResponseEntity<List<Map<String, Object>>> all(Authentication authentication) {
        requireOfficer(authentication);
        List<Map<String, Object>> out = new ArrayList<>();
        for (FraudReport r : repository.findAllByOrderByCreatedAtDesc()) {
            out.add(toOfficerView(r));
        }
        return ResponseEntity.ok(out);
    }

    @PatchMapping("/{id}")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<Map<String, Object>> update(@PathVariable Long id, @RequestBody Map<String, String> body,
                                                      Authentication authentication) {
        User officer = requireOfficer(authentication);
        FraudReport report = repository.findById(id).orElseThrow(() -> new IllegalArgumentException("Report not found."));
        String oldStatus=report.getStatus();
        String status = body.get("status");
        if (status != null) {
            status = status.trim().toUpperCase();
            if (!STATUSES.contains(status)) {
                throw new IllegalArgumentException("Unknown status.");
            }
            report.setStatus(status);
        }
        String notes = body.get("notes");
        if (notes != null) {
            notes = notes.trim();
            if (notes.length() > 2000) {
                throw new IllegalArgumentException("Notes are too long (max 2000 characters).");
            }
            report.setOfficerNotes(notes.isEmpty() ? null : notes);
        }
        report.setReviewedBy(officer.getUsername());
        if(operations!=null)operations.syncLegacyReport(scope(officer),report,!java.util.Objects.equals(oldStatus,report.getStatus()));
        return ResponseEntity.ok(toOfficerView(repository.save(report)));
    }

    /** Officer replies to the customer. The customer sees it under their report. Internal notes stay private. */
    @PostMapping("/{id}/reply")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<Map<String, Object>> reply(@PathVariable Long id, @RequestBody Map<String, String> body,
                                                     Authentication authentication) {
        User officer = requireOfficer(authentication);
        FraudReport report = repository.findById(id).orElseThrow(() -> new IllegalArgumentException("Report not found."));
        String text = body.getOrDefault("message", "").trim();
        if (text.length() < 2 || text.length() > 2000) {
            throw new IllegalArgumentException("Reply must be 2-2000 characters.");
        }
        if(operations!=null)operations.syncLegacyReport(scope(officer),report,false);
        messageRepository.save(FraudReportMessage.builder()
                .reportId(report.getId())
                .authorRole("OFFICER")
                .authorName("SmartBank Support")
                .message(text)
                .build());
        report.setReviewedBy(officer.getUsername());
        repository.save(report);
        notifyCustomerOfReply(report);
        return ResponseEntity.ok(toOfficerView(report));
    }

    /** AI-written summary for an officer to review. It is a suggestion only and changes nothing. */
    @PostMapping("/{id}/summary")
    public ResponseEntity<Map<String, Object>> summary(@PathVariable Long id, Authentication authentication) {
        requireOfficer(authentication);
        FraudReport r = repository.findById(id).orElseThrow(() -> new IllegalArgumentException("Report not found."));
        String text = "Category: "+r.getCategory()+". Status: "+r.getStatus()+". ";
        if(transactions!=null&&r.getTransactionReference()!=null){
            var tx=transactions.findByTransactionReference(r.getTransactionReference()).orElse(null);
            if(tx!=null&&tx.getSourceAccount().getCustomer().getUser().getId().equals(r.getReporterUserId()))
                text+="Stored evidence: "+tx.getStatus()+", risk score "+tx.getRiskScore()+", reason codes "+(tx.getRiskCodes()==null?"none":tx.getRiskCodes())+". ";
            else text+="No matching owned transfer was verified. ";
        }
        text += "Review the reported incident and independently verify the transaction evidence. Contact the customer through an authenticated channel; never request their PIN or OTP. Record the findings and escalate suspected fraud. Human review required.";
        return ResponseEntity.ok(Map.of("summary", text));
    }

    private List<Map<String, Object>> repliesOf(FraudReport r) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (FraudReportMessage m : messageRepository.findByReportIdOrderByCreatedAtAsc(r.getId())) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", m.getId());
            x.put("from", m.getAuthorName());
            x.put("message", m.getMessage());
            x.put("createdAt", m.getCreatedAt());
            out.add(x);
        }
        return out;
    }

    /** What a customer may see: their report, its status and officer replies, but never internal notes. */
    private Map<String, Object> toCustomerView(FraudReport r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("category", r.getCategory());
        m.put("transactionReference", r.getTransactionReference());
        m.put("description", r.getDescription());
        m.put("status", r.getStatus());
        m.put("createdAt", r.getCreatedAt());
        m.put("updatedAt", r.getUpdatedAt());
        m.put("replies", repliesOf(r));
        return m;
    }

    private void notifyCustomerOfReply(FraudReport report) {
        CompletableFuture.runAsync(() -> {
            try {
                userRepository.findById(report.getReporterUserId()).ifPresent(u -> {
                    if (u.getEmail() != null && !u.getEmail().isBlank()) {
                        mailService.send(u.getEmail(), "SmartBank: reply to your fraud report #" + report.getId(),
                                "Hello " + u.getUsername() + ",\n\nOur team replied to your fraud report #" + report.getId()
                                        + ". Sign in to SmartBank and open the Safety Center to read it.\n\n"
                                        + "SmartBank will never ask for your password, PIN or OTP.\n\n- SmartBank");
                    }
                });
            } catch (Exception e) {
                log.warn("Reply notification failed: {}", e.getMessage());
            }
        });
    }

    private Map<String, Object> toOfficerView(FraudReport r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("category", r.getCategory());
        m.put("transactionReference", r.getTransactionReference());
        m.put("description", r.getDescription());
        m.put("status", r.getStatus());
        m.put("officerNotes", r.getOfficerNotes());
        m.put("reviewedBy", r.getReviewedBy());
        m.put("createdAt", r.getCreatedAt());
        m.put("updatedAt", r.getUpdatedAt());
        m.put("replies", repliesOf(r));
        m.put("reporter", userRepository.findById(r.getReporterUserId()).map(User::getUsername).orElse("unknown"));
        return m;
    }

    private void notifyAsync(User reporter, FraudReport report) {
        String tenant=com.fayaz.smartbank.enterprise.TenantContext.current();
        CompletableFuture.runAsync(() -> {
            try {
                if (reporter.getEmail() != null && !reporter.getEmail().isBlank()) {
                    mailService.send(reporter.getEmail(), "SmartBank: we received your fraud report #" + report.getId(),
                            "Hello " + reporter.getUsername() + ",\n\nWe received your fraud report (#" + report.getId()
                                    + ", " + report.getCategory() + "). Our team will review it.\n\n"
                                    + "If money is at risk right now, contact your bank immediately. "
                                    + "SmartBank will never ask for your password, PIN or OTP.\n\n- SmartBank");
                }
                for (User officer : userRepository.findByRoleInTenant(Role.BANK_OFFICER,tenant)) {
                    if (officer.getStatus()==com.fayaz.smartbank.entity.UserStatus.ACTIVE && officer.getEmail() != null && !officer.getEmail().isBlank()) {
                        mailService.send(officer.getEmail(), "New fraud report #" + report.getId() + " (" + report.getCategory() + ")",
                                "A customer (" + reporter.getUsername() + ") submitted a fraud report. "
                                        + "Open the Fraud Cases page in SmartBank to review it.");
                    }
                }
            } catch (Exception e) {
                log.warn("Fraud report notification failed: {}", e.getMessage());
            }
        });
    }

    private com.fayaz.smartbank.enterprise.EnterpriseAccess.Scope scope(User u){return new com.fayaz.smartbank.enterprise.EnterpriseAccess.Scope(com.fayaz.smartbank.enterprise.TenantContext.current(),u.getId(),u.getRole());}
    private User requireOfficer(Authentication authentication) {
        User user = currentUser(authentication);
        if (user.getRole()!=Role.BANK_OFFICER&&user.getRole()!=Role.RISK_ANALYST) {
            throw new AccessDeniedException("Officers only");
        }
        return user;
    }

    private User currentUser(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof User user)) {
            throw new AccessDeniedException("Authentication required");
        }
        return user;
    }
}
