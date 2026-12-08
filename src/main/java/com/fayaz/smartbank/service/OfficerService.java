package com.fayaz.smartbank.service;

import com.fayaz.smartbank.entity.Transaction;
import com.fayaz.smartbank.entity.Role;
import com.fayaz.smartbank.entity.User;
import com.fayaz.smartbank.entity.UserStatus;
import com.fayaz.smartbank.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

@Service
public class OfficerService {
    private final TransactionService transactionService;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final com.fayaz.smartbank.enterprise.TenantDirectory tenants;

    public OfficerService(TransactionService transactionService, UserRepository userRepository, PasswordEncoder passwordEncoder, com.fayaz.smartbank.enterprise.TenantDirectory tenants) {
        this.transactionService = transactionService;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tenants=tenants;
    }

    @Transactional
    public User createOfficer(String username, String email, String password) {
        if(!com.fayaz.smartbank.enterprise.EnterpriseAccess.DEFAULT.equals(com.fayaz.smartbank.enterprise.TenantContext.current()))throw new org.springframework.security.access.AccessDeniedException("Use institution administrator maker-checker onboarding.");
        String cleanUsername = username == null ? "" : username.trim();
        String cleanEmail = email == null ? "" : email.trim().toLowerCase();
        if (userRepository.existsByUsername(cleanUsername)) {
            throw new RuntimeException("Username already exists");
        }
        if (userRepository.existsByEmail(cleanEmail)) {
            throw new RuntimeException("Email already exists");
        }
        User officer = User.builder()
                .username(cleanUsername)
                .email(cleanEmail)
                .password(passwordEncoder.encode(password))
                .role(Role.BANK_OFFICER)
                .status(UserStatus.ACTIVE)
                .build();
        User saved=userRepository.save(officer);
        tenants.enroll(saved.getId(),com.fayaz.smartbank.enterprise.TenantContext.current());
        return saved;
    }
    public Transaction approveTransaction(Long transactionId, String reason) {
        return transactionService.approvePendingTransaction(transactionId,reason);
    }
    public Transaction rejectTransaction(Long transactionId) {
        return transactionService.rejectPendingTransaction(transactionId, "Rejected by bank officer");
    }
    public Transaction rejectTransaction(Long transactionId, String reason) {
        return transactionService.rejectPendingTransaction(transactionId, reason);
    }
}
