package com.bebone.security;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Login, token lifecycle and current identity")
public class AuthController {
    private final AuthService service;
    private final AccountSecurityService accountSecurity;

    public AuthController(AuthService service, AccountSecurityService accountSecurity) {
        this.service = service;
        this.accountSecurity = accountSecurity;
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate a named user and issue access and refresh tokens (or MFA challenge)")
    public Object login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return service.login(request, httpRequest);
    }

    @PostMapping("/password/forgot")
    @Operation(summary = "Request a password reset token (always returns a generic response)")
    public AuthDtos.PasswordForgotResponse forgotPassword(@Valid @RequestBody AuthDtos.PasswordForgotRequest request,
                                                          HttpServletRequest httpRequest) {
        return accountSecurity.forgotPassword(request, httpRequest);
    }

    @PostMapping("/password/reset")
    @Operation(summary = "Reset a password using a valid reset token and revoke active sessions")
    public AuthDtos.MessageResponse resetPassword(@Valid @RequestBody AuthDtos.PasswordResetRequest request) {
        return accountSecurity.resetPassword(request);
    }

    @PostMapping("/mfa/enroll")
    @Operation(summary = "Start TOTP multi-factor enrollment and return a provisioning secret")
    public AuthDtos.MfaEnrollResponse enrollMfa() {
        return accountSecurity.enrollMfa();
    }

    @PostMapping("/mfa/verify")
    @Operation(summary = "Verify a TOTP code to activate multi-factor authentication")
    public AuthDtos.MfaStatusResponse verifyMfa(@Valid @RequestBody AuthDtos.MfaCodeRequest request) {
        return accountSecurity.verifyMfa(request);
    }

    @PostMapping("/mfa/disable")
    @Operation(summary = "Disable multi-factor authentication after verifying a TOTP code")
    public AuthDtos.MfaStatusResponse disableMfa(@Valid @RequestBody AuthDtos.MfaCodeRequest request) {
        return accountSecurity.disableMfa(request);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate a refresh token and issue a new access token")
    public TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return service.refresh(request);
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke refresh tokens and invalidate existing access tokens")
    public void logout(@RequestBody(required = false) RefreshRequest request) {
        service.logout(request == null ? null : request.refreshToken());
    }

    @GetMapping("/me")
    @Operation(summary = "Return the authenticated user's roles, permissions and location scope")
    public UserInfo me() {
        return service.me();
    }
}
