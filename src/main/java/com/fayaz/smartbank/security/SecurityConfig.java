package com.fayaz.smartbank.security;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import lombok.RequiredArgsConstructor;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Value("${smartbank.allowed-origins:http://localhost:5173,http://localhost:5174}")
    private List<String> allowedOrigins;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http
    ) throws Exception {

        http
                .csrf(csrf -> csrf.disable())

                .cors(cors -> cors.configurationSource(
                        corsConfigurationSource()
                ))

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authorizeHttpRequests(auth -> auth

                        // =====================================
                        // PUBLIC
                        // =====================================

                        .requestMatchers(
                                "/api/auth/institutions", "/api/auth/register", "/api/auth/verify-registration", "/api/auth/login", "/api/auth/verify-mfa", "/api/auth/forgot-password", "/api/auth/reset-password",
                                "/actuator/health", "/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/api/public/cancel-hold"
                        ).permitAll()

                        // =====================================
                        // CUSTOMER'S OWN PROFILE
                        // =====================================

                        .requestMatchers(
                                "/api/customers/me",
                                "/api/customers/me/**"
                        ).hasRole("CUSTOMER")

                        // =====================================
                        // CUSTOMER MANAGEMENT
                        // BANK OFFICER ONLY
                        // =====================================

                        .requestMatchers(
                                "/api/customers/**"
                        ).hasRole("BANK_OFFICER")

                        // =====================================
                        // ADMIN
                        // =====================================

                        .requestMatchers(
                                "/api/admin/**"
                        ).hasRole("BANK_OFFICER")

                        // =====================================
                        // OFFICER
                        // =====================================

                        .requestMatchers(
                                "/api/officer/**"
                        ).hasRole("BANK_OFFICER")

                        // =====================================
                        // RISK
                        // =====================================

                        .requestMatchers(
                                "/api/risk/**"
                        ).hasAnyRole(
                                "RISK_ANALYST",
                                "BANK_OFFICER"
                        )

                        // =====================================
                        // EVERYTHING ELSE
                        // =====================================

                        .requestMatchers("/api/kyc/**").hasRole("CUSTOMER")
                        .anyRequest()
                        .authenticated()
                )

                .addFilterBefore(
                        jwtAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class
                );

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration configuration =
                new CorsConfiguration();

        // Comma-separated list of allowed origin patterns, e.g.
        // https://smartbank.vercel.app,https://*.vercel.app
        configuration.setAllowedOriginPatterns(allowedOrigins);

        configuration.setAllowedMethods(
                List.of(
                        "GET",
                        "POST",
                        "PUT",
                        "PATCH",
                        "DELETE",
                        "OPTIONS"
                )
        );

        configuration.setAllowedHeaders(
                List.of(
                        "Authorization",
                        "Content-Type", "X-SmartBank-Device", "X-SmartBank-Signature"
                )
        );

        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration(
                "/**",
                configuration
        );

        return source;
    }
}