package com.fayaz.smartbank.enterprise;

import com.fayaz.smartbank.entity.*;
import com.fayaz.smartbank.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class EnterpriseBootstrap {
    @Bean ApplicationRunner bootstrapPlatformAdmin(UserRepository users, PasswordEncoder passwords,
            @Value("${smartbank.enterprise.admin-username:}") String username,
            @Value("${smartbank.enterprise.admin-email:}") String email,
            @Value("${smartbank.enterprise.admin-password:}") String password) {
        return args -> {
            if (username.isBlank() && email.isBlank() && password.isBlank()) return;
            if (!username.matches("[a-zA-Z0-9_.-]{3,50}") || !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")
                    || email.length()>100 || password.length()<16 || password.length()>64)
                throw new IllegalStateException("Invalid platform bootstrap configuration (minimum 16-character password).");
            var existing = users.findByUsername(username);
            if (existing.isPresent()) {
                if (existing.get().getRole()!=Role.PLATFORM_ADMIN || !existing.get().getEmail().equalsIgnoreCase(email))
                    throw new IllegalStateException("Platform bootstrap identity conflicts with an existing account.");
                return; // never reset a password or promote a pre-existing user
            }
            if (users.existsByEmail(email)) throw new IllegalStateException("Platform bootstrap email already in use.");
            users.save(User.builder().username(username).email(email).password(passwords.encode(password))
                    .role(Role.PLATFORM_ADMIN).status(UserStatus.ACTIVE).build());
        };
    }
}
