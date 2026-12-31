package com.bebone.security;

import com.bebone.audit.AuditService;
import com.bebone.users.PasswordResetToken;
import com.bebone.users.PasswordResetTokenRepository;
import com.bebone.users.User;
import com.bebone.users.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Map;

@Service
public class AccountSecurityService {
    private static final int RESET_TTL_MINUTES = 15;
    private static final String GENERIC_RESET_MESSAGE =
            "If an active account matches, password reset instructions are available.";

    private final UserRepository users;
    private final PasswordResetTokenRepository resetTokens;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokens;
    private final JwtService jwtService;
    private final TotpService totpService;
    private final LoginRateLimiter rateLimiter;
    private final AuditService auditService;
    private final boolean exposeResetToken;
    private final String issuer;
    private final SecureRandom random = new SecureRandom();

    public AccountSecurityService(UserRepository users, PasswordResetTokenRepository resetTokens,
                                  PasswordEncoder passwordEncoder, RefreshTokenService refreshTokens,
                                  JwtService jwtService, TotpService totpService,
                                  LoginRateLimiter rateLimiter, AuditService auditService,
                                  @Value("${bebone.security.password-reset-expose-token:true}") boolean exposeResetToken,
                                  @Value("${bebone.security.issuer:bebone}") String issuer) {
        this.users = users;
        this.resetTokens = resetTokens;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokens = refreshTokens;
        this.jwtService = jwtService;
        this.totpService = totpService;
        this.rateLimiter = rateLimiter;
        this.auditService = auditService;
        this.exposeResetToken = exposeResetToken;
        this.issuer = issuer;
    }

    public AuthDtos.PasswordForgotResponse forgotPassword(AuthDtos.PasswordForgotRequest request,
                                                          HttpServletRequest httpRequest) {
        String key = "pwreset|" + clientIp(httpRequest) + "|" + request.usernameOrEmail().trim().toLowerCase();
        if (!rateLimiter.allow(key)) {
            auditService.record(null, request.usernameOrEmail(), "PASSWORD_RESET_RATE_LIMITED", "SECURITY", null,
                    "Password reset request rate limit exceeded", null);
            throw new TooManyLoginAttemptsException("Too many password reset requests; try again later");
        }
        String identifier = request.usernameOrEmail().trim();
        User user = users.findByUsernameIgnoreCaseOrEmailIgnoreCase(identifier, identifier).orElse(null);
        String rawToken = null;
        OffsetDateTime expiresAt = null;
        if (user != null && user.getStatus() == User.Status.ACTIVE) {
            OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
            expiresAt = now.plusMinutes(RESET_TTL_MINUTES);
            byte[] bytes = new byte[32];
            random.nextBytes(bytes);
            rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            for (PasswordResetToken previous : resetTokens.findActiveByUserId(user.getId(), now)) {
                previous.markUsed(now);
            }
            resetTokens.save(new PasswordResetToken(user, jwtService.hashToken(rawToken), expiresAt));
            auditService.record(user.getId(), user.getUsername(), "PASSWORD_RESET_REQUESTED", "SECURITY",
                    String.valueOf(user.getId()), "Password reset token issued", Map.of("expiresAt", expiresAt.toString()));
        } else {
            auditService.record(null, identifier, "PASSWORD_RESET_REQUESTED", "SECURITY", null,
                    "Password reset requested for non-matching or inactive account", null);
        }
        return new AuthDtos.PasswordForgotResponse(GENERIC_RESET_MESSAGE,
                exposeResetToken ? rawToken : null, exposeResetToken ? expiresAt : null);
    }

    @Transactional
    public AuthDtos.MessageResponse resetPassword(AuthDtos.PasswordResetRequest request) {
        PasswordPolicy.validate(request.newPassword());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        PasswordResetToken token = resetTokens.findByTokenHash(jwtService.hashToken(request.token()))
                .orElseThrow(() -> new IllegalArgumentException("Reset token is invalid, expired or already used"));
        if (token.getUsedAt() != null || !token.getExpiresAt().isAfter(now)) {
            throw new IllegalArgumentException("Reset token is invalid, expired or already used");
        }
        User user = token.getUser();
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.invalidateTokens();
        user.clearLockout();
        users.save(user);
        token.markUsed(now);
        for (PasswordResetToken other : resetTokens.findActiveByUserId(user.getId(), now)) {
            other.markUsed(now);
        }
        refreshTokens.revokeAllForUser(user.getId());
        auditService.record(user.getId(), user.getUsername(), "PASSWORD_RESET_COMPLETED", "SECURITY",
                String.valueOf(user.getId()), "Password reset completed and sessions revoked", null);
        return new AuthDtos.MessageResponse("Password has been reset; sign in with the new password");
    }

    @Transactional
    public AuthDtos.MfaEnrollResponse enrollMfa() {
        User user = requireCurrentUser();
        String secret = totpService.generateSecret();
        user.startMfaEnrollment(secret);
        users.save(user);
        auditService.record(user.getId(), user.getUsername(), "MFA_ENROLLMENT_STARTED", "SECURITY",
                String.valueOf(user.getId()), "Multi-factor enrollment started", null);
        return new AuthDtos.MfaEnrollResponse(secret, totpService.buildOtpAuthUri(issuer, user.getUsername(), secret),
                6, 30);
    }

    @Transactional
    public AuthDtos.MfaStatusResponse verifyMfa(AuthDtos.MfaCodeRequest request) {
        User user = requireCurrentUser();
        String secret = user.getMfaPendingSecret() != null ? user.getMfaPendingSecret() : user.getMfaSecret();
        if (secret == null || !totpService.verifyCode(secret, request.code(), Instant.now())) {
            throw new IllegalArgumentException("Invalid multi-factor authentication code");
        }
        user.enableMfa();
        users.save(user);
        auditService.record(user.getId(), user.getUsername(), "MFA_ENABLED", "SECURITY",
                String.valueOf(user.getId()), "Multi-factor authentication enabled", null);
        return new AuthDtos.MfaStatusResponse(true, false);
    }

    @Transactional
    public AuthDtos.MfaStatusResponse disableMfa(AuthDtos.MfaCodeRequest request) {
        User user = requireCurrentUser();
        if (user.isMfaEnabled()) {
            if (!totpService.verifyCode(user.getMfaSecret(), request.code(), Instant.now())) {
                throw new IllegalArgumentException("Invalid multi-factor authentication code");
            }
            user.disableMfa();
            users.save(user);
            auditService.record(user.getId(), user.getUsername(), "MFA_DISABLED", "SECURITY",
                    String.valueOf(user.getId()), "Multi-factor authentication disabled", null);
        } else if (user.getMfaPendingSecret() != null) {
            user.disableMfa();
            users.save(user);
        }
        return new AuthDtos.MfaStatusResponse(false, false);
    }

    private User requireCurrentUser() {
        BeboneUserDetails principal = currentPrincipal();
        return users.findById(principal.userId()).orElseThrow(() -> new IllegalArgumentException("User not found"));
    }

    private BeboneUserDetails currentPrincipal() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof BeboneUserDetails details)) {
            throw new InvalidTokenException("Authentication required");
        }
        return details;
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        return (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
    }
}
