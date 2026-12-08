package com.fayaz.smartbank.service;
import com.fayaz.smartbank.repository.CustomerNotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class NotificationDelivery {
    private final CustomerNotificationRepository notifications;
    private final MailService mail;
    private final com.fayaz.smartbank.repository.TransactionRepository transactions;
    private final HoldSecrets secrets;
    @org.springframework.beans.factory.annotation.Value("${smartbank.frontend-url:http://localhost:5173}") private String frontendUrl;
    private String cancelLink(com.fayaz.smartbank.entity.CustomerNotification n) {
        if(!"Transfer held".equals(n.getTitle())) return "";
        return transactions.findByTransactionReference(n.getReference())
          .filter(t->t.getCancelNonce()!=null && t.getHoldUntil()!=null && t.getHoldUntil().isAfter(LocalDateTime.now()))
          .map(t->"\nCancel this hold: "+frontendUrl.replaceFirst("/$","")+"/cancel-hold?token="+secrets.cancelToken(t.getCancelNonce())).orElse("");
    }
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(NotificationDelivery.class);

    // The feed is committed with the transfer; delivery retries independently of balances.
    @org.springframework.beans.factory.annotation.Autowired private com.fayaz.smartbank.enterprise.TenantDirectory tenants;
    @Scheduled(fixedDelay = 15000)
    public void deliver() {
        for(String t:tenants.activeTenants()) com.fayaz.smartbank.enterprise.TenantContext.run(t,this::deliverTenant);
    }
    private void deliverTenant() {
        if (!mail.isConfigured()) return;
        for (var n : notifications.findTop20BySentAtIsNullAndNextAttemptAtBeforeAndEmailAttemptsLessThanOrderByCreatedAtAsc(LocalDateTime.now(), 5)) {
            try {
                mail.send(n.getEmail(), "SmartBank: " + n.getTitle(), n.getMessage() + cancelLink(n) + "\nNever share your OTP or password.");
                n.setSentAt(LocalDateTime.now());
            } catch (RuntimeException ex) {
                log.warn("Notification {} email delivery failed", n.getId());
                n.setEmailAttempts(n.getEmailAttempts() + 1);
                n.setNextAttemptAt(LocalDateTime.now().plusMinutes(5L * n.getEmailAttempts()));
            }
            notifications.recordDelivery(n.getId(), n.getSentAt(), n.getEmailAttempts(), n.getNextAttemptAt());
        }
    }
}
