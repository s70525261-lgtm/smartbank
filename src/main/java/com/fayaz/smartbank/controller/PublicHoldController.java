package com.fayaz.smartbank.controller;
import com.fayaz.smartbank.service.TransactionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController @RequestMapping("/api/public") @RequiredArgsConstructor
public class PublicHoldController {
 private final TransactionService transfers;
 @org.springframework.beans.factory.annotation.Autowired(required=false) private com.fayaz.smartbank.enterprise.TenantDirectory tenants;
 public record CancelRequest(String token) {}
 @PostMapping("/cancel-hold")
 public Map<String,String> cancel(@RequestBody(required=false) CancelRequest request) {
  String token=request==null?null:request.token();
  if(tenants==null) transfers.cancelByToken(token);
  else if(token!=null&&token.matches("[A-Za-z0-9_-]{43}")) {
   String tenant=tenants.cancellationTenant(com.fayaz.smartbank.service.HoldSecrets.hash(token));
   if(tenant!=null) com.fayaz.smartbank.enterprise.TenantContext.run(tenant,()->transfers.cancelByToken(token));
  }
  return Map.of("message","If the link was valid and the transfer was still held, it has been cancelled. Sign in to check your transactions.");
 }
}
