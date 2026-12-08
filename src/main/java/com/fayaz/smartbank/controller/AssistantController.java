package com.fayaz.smartbank.controller;

import com.fayaz.smartbank.service.AssistantService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/assistant")
@RequiredArgsConstructor
public class AssistantController {

    private final AssistantService assistant;
    private final com.fayaz.smartbank.enterprise.EnterpriseAccess access;
    private final com.fayaz.smartbank.enterprise.EnterpriseKnowledge knowledge;
    private final com.fayaz.smartbank.enterprise.BankingPolicy policy;
    private final com.fayaz.smartbank.service.TransactionService transactions;

    @GetMapping("/held-transfer/{reference}")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Map<String, Object> explainHeld(@PathVariable String reference, org.springframework.security.core.Authentication auth) {
        var tx = transactions.getByReference(reference);
        if (auth == null || !(auth.getPrincipal() instanceof com.fayaz.smartbank.entity.User user)
                || user.getRole() != com.fayaz.smartbank.entity.Role.CUSTOMER
                || !tx.getSourceAccount().getCustomer().getUser().getId().equals(user.getId()))
            throw new org.springframework.security.access.AccessDeniedException("Not your transfer");
        return Map.of("reply", assistant.explainHeld(tx.getRiskCodes(), tx.getStatus()));
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status() {
        return ResponseEntity.ok(Map.of("available", policy.active().policy().aiEnabled()));
    }

    @PostMapping("/chat")
    public ResponseEntity<Map<String, Object>> chat(@RequestBody Map<String, String> body, org.springframework.security.core.Authentication auth) {
        String q = body.getOrDefault("message", "").trim();
        if (q.isEmpty() || q.length() > 800) {
            throw new IllegalArgumentException("Message must be 1-800 characters.");
        }
        var result=knowledge.ask(access.tenant(auth),q);
        if(result.sources().isEmpty()){
            String lower=q.toLowerCase(java.util.Locale.ROOT);
            String reply=result.answer();
            if(lower.contains("phishing")||lower.contains("scam"))reply="Never share an OTP, PIN, password or screen access. Verify requests through official bank channels, and report suspected scams in Safety Center.";
            else if(lower.contains("safely")||lower.contains("safe transfer"))reply="Verify the beneficiary and amount independently. Do not transfer money under pressure. If a transfer is held, use its explanation in your Transactions page.";
            else if(lower.contains("lose my phone")||lower.contains("lost phone"))reply="Contact the bank using an official channel, secure your email and mobile account, and review or revoke trusted devices in Security.";
            return ResponseEntity.ok(Map.of("reply",reply,"mode","LOCAL_SAFETY"));
        }
        StringBuilder reply=new StringBuilder(result.answer());
        int i=0;
        for(var source:result.sources())reply.append("\n\n[").append(++i).append("] ").append(source.title()).append(" · v").append(source.version()).append(" · p. ").append(source.page()).append("\n").append(source.passage());
        return ResponseEntity.ok(Map.of("reply",reply.toString(),"mode",result.mode()));
    }
}
