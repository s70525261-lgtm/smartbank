package com.fayaz.smartbank.service;
import com.fayaz.smartbank.entity.TransactionStatus;
import com.fayaz.smartbank.repository.TransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.*;
import java.util.List;
@Component @RequiredArgsConstructor
public class HoldReleaseJob {
 private final TransactionRepository transactions;
 private final TransactionService transfers;
 private final Clock clock;
 private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(HoldReleaseJob.class);
 @org.springframework.beans.factory.annotation.Autowired(required=false) private com.fayaz.smartbank.enterprise.TenantDirectory tenants;
 @Scheduled(fixedDelay=60000)
 public void releaseDue() {
  if(tenants==null){releaseTenant();return;}
  for(String t:tenants.activeTenants()) com.fayaz.smartbank.enterprise.TenantContext.run(t,this::releaseTenant);
 }
 private void releaseTenant(){
  for(Long id:transactions.findDueHolds(List.of(TransactionStatus.PENDING,TransactionStatus.BLOCKED),LocalDateTime.now(clock))) {
   try {transfers.processDueHold(id);} catch(RuntimeException ex){log.warn("Hold processing failed for ID {}; will retry",id);}
  }
 }
}
