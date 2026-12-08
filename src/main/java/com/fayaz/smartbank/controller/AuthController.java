package com.fayaz.smartbank.controller;

import com.fayaz.smartbank.entity.User;
import com.fayaz.smartbank.service.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final com.fayaz.smartbank.enterprise.TenantDirectory tenants;

    @GetMapping("/institutions") public Object institutions(){return tenants.publicInstitutions();}
    private final com.fayaz.smartbank.enterprise.EnterpriseMfa enterpriseMfa;

    // =========================================================
    // REGISTER
    // =========================================================

    @PostMapping("/register")
    public ResponseEntity<AuthService.RegistrationResponse> register(
            @Valid @RequestBody RegisterRequest request
    ) {

        AuthService.RegistrationResponse response =
                com.fayaz.smartbank.enterprise.TenantContext.within(tenants.active(request.institution()), () -> authService.register(
                        request.username(),
                        request.email(),
                        request.password(),
                        request.fullName(),
                        request.phone(),
                        request.dateOfBirth()
                ));

        return ResponseEntity
                .status(HttpStatus.OK)
                .body(response);
    }

    @PostMapping("/verify-registration")
    public ResponseEntity<AuthService.AuthResponse> verifyRegistration(
            @Valid @RequestBody VerifyRegistrationRequest request) {
        return ResponseEntity.ok(com.fayaz.smartbank.enterprise.TenantContext.within(tenants.registrationTenant(request.email()), ()->authService.verifyRegistration(request.email(), request.otp())));
    }

    // =========================================================
    // LOGIN
    // =========================================================

    @PostMapping("/login")
    public ResponseEntity<Object> login(
            @Valid @RequestBody LoginRequest request
    ) {

        AuthService.AuthResponse response =
                authService.login(
                        request.username(),
                        request.password()
                );

        return ResponseEntity.ok(enterpriseMfa.afterPassword(response));
    }

    @PostMapping("/verify-mfa")
    public ResponseEntity<AuthService.AuthResponse> verifyMfa(@RequestBody com.fayaz.smartbank.enterprise.EnterpriseMfa.Verify request){return ResponseEntity.ok(enterpriseMfa.verify(request));}

    @PostMapping("/forgot-password")
    public ResponseEntity<PasswordResetResponse> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request) {
        String resetToken = authService.requestPasswordReset(request.usernameOrEmail());
        return ResponseEntity.ok(new PasswordResetResponse(
                "If the account exists, a password reset link has been sent to the registered email address."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request.token(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    // =========================================================
    // CHANGE PASSWORD
    // =========================================================

    @PutMapping("/change-password")
    public ResponseEntity<Void> changePassword(
            Authentication authentication,
            @Valid @RequestBody ChangePasswordRequest request
    ) {

        User user =
                (User) authentication.getPrincipal();

        authService.changePassword(
                user,
                request.currentPassword(),
                request.newPassword()
        );

        return ResponseEntity.noContent().build();
    }

    // =========================================================
    // REGISTER REQUEST
    // =========================================================

    public record RegisterRequest(

            @NotBlank
            @Size(min = 4, max = 50)
            String username,

            @NotBlank
            @Email
            @Size(max = 100)
            String email,

            @NotBlank
            @Size(min = 6, max = 100)
            String password,

            @Size(max = 100)
            String fullName,

            @Size(max = 20)
            String phone,

            java.time.LocalDate dateOfBirth,
            @Size(max=32) String institution
    ) {
    }

    // =========================================================
    // LOGIN REQUEST
    // =========================================================

    public record VerifyRegistrationRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 6, max = 6) String otp
    ) {}

    public record LoginRequest(

            @NotBlank
            String username,

            @NotBlank
            String password
    ) {
    }

    public record ForgotPasswordRequest(
            @NotBlank String usernameOrEmail
    ) {}

    public record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 6, max = 100) String newPassword
    ) {}

    public record PasswordResetResponse(String message) {}

    // =========================================================
    // CHANGE PASSWORD REQUEST
    // =========================================================

    public record ChangePasswordRequest(

            @NotBlank(
                    message = "Current password is required"
            )
            String currentPassword,

            @NotBlank(
                    message = "New password is required"
            )
            @Size(
                    min = 6,
                    max = 100,
                    message = "New password must be between 6 and 100 characters"
            )
            String newPassword
    ) {
    }
}