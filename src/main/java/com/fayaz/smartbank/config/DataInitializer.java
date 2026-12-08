package com.fayaz.smartbank.config;

import com.fayaz.smartbank.entity.Role;
import com.fayaz.smartbank.entity.User;
import com.fayaz.smartbank.entity.UserStatus;
import com.fayaz.smartbank.repository.UserRepository;
import com.fayaz.smartbank.repository.AccountRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class DataInitializer {

    @Bean
    CommandLineRunner createBankOfficer(
            UserRepository userRepository,
            AccountRepository accountRepository,
            PasswordEncoder passwordEncoder,
            @Value("${smartbank.officer.password:}") String officerPassword
    ) {
        return args -> {

            accountRepository.findAll().stream()
                    .filter(account -> account.getIfscCode() == null || account.getIfscCode().isBlank())
                    .forEach(account -> { account.setIfscCode("SBNK0000001"); accountRepository.save(account); });

            if (!officerPassword.isBlank() && userRepository.findByUsername("officer").isEmpty()) {

                User officer = User.builder()
                        .username("officer")
                        .email("officer@smartbank.com")
                        .password(
                                passwordEncoder.encode(officerPassword)
                        )
                        .role(Role.BANK_OFFICER)
                        .status(UserStatus.ACTIVE)
                        .build();

                userRepository.save(officer);

                System.out.println(
                        "Default bank officer created (username: officer). Set SMARTBANK_OFFICER_PASSWORD to change the password."
                );
            }
        };
    }
}