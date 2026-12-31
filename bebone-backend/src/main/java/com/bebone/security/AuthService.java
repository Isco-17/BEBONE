package com.bebone.security;

import com.bebone.audit.AuditService;
import com.bebone.users.User;
import com.bebone.users.UserRepository;
import com.bebone.users.UserRoleRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

@Service
public class AuthService {
    private static final int MAX_FAILED_LOGINS = 5;
    private static final int LOCK_MINUTES = 15;

    private final UserRepository users;
    private final UserRoleRepository userRoles;
    private final BeboneUserDetailsService userDetailsService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokens;
    private final LoginRateLimiter rateLimiter;
    private final AuditService auditService;
    private final TotpService totpService;

    public AuthService(UserRepository users, UserRoleRepository userRoles,
                       BeboneUserDetailsService userDetailsService, PasswordEncoder passwordEncoder,
                       JwtService jwtService, RefreshTokenService refreshTokens,
                       LoginRateLimiter rateLimiter, AuditService auditService,
                       TotpService totpService) {
        this.users = users;
        this.userRoles = userRoles;
        this.userDetailsService = userDetailsService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokens = refreshTokens;
        this.rateLimiter = rateLimiter;
        this.auditService = auditService;
        this.totpService = totpService;
    }

    public Object login(LoginRequest request, HttpServletRequest httpRequest) {
        String rateKey = clientIp(httpRequest) + "|" + request.username().toLowerCase();
        if (!rateLimiter.allow(rateKey)) {
            auditService.record(null, request.username(), "LOGIN_RATE_LIMITED", "SECURITY", null,
                    "Login rate limit exceeded", null);
            throw new TooManyLoginAttemptsException("Too many login attempts; try again later");
        }
        User user = users.findByUsernameIgnoreCase(request.username()).orElse(null);
        if (user == null) {
            auditService.record(null, request.username(), "LOGIN_FAILED", "SECURITY", null,
                    "Unknown username", null);
            throw new BadCredentialsException("Invalid username or password");
        }
        OffsetDateTime now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        if (user.getStatus() != User.Status.ACTIVE) {
            auditService.record(user.getId(), user.getUsername(), "LOGIN_DENIED", "SECURITY",
                    String.valueOf(user.getId()), "Disabled account attempted login", null);
            throw new BadCredentialsException("Invalid username or password");
        }
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            auditService.record(user.getId(), user.getUsername(), "LOGIN_DENIED", "SECURITY",
                    String.valueOf(user.getId()), "Locked account attempted login", null);
            throw new BadCredentialsException("Invalid username or password");
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            user.recordFailedLogin(MAX_FAILED_LOGINS, LOCK_MINUTES, now);
            users.save(user);
            auditService.record(user.getId(), user.getUsername(), "LOGIN_FAILED", "SECURITY",
                    String.valueOf(user.getId()), "Invalid password", null);
            throw new BadCredentialsException("Invalid username or password");
        }
        if (user.isMfaEnabled()) {
            if (request.mfaCode() == null || request.mfaCode().isBlank()) {
                return new AuthDtos.MfaChallengeResponse(true, "Multi-factor authentication code required");
            }
            if (!totpService.verifyCode(user.getMfaSecret(), request.mfaCode(), java.time.Instant.now())) {
                user.recordFailedLogin(MAX_FAILED_LOGINS, LOCK_MINUTES, now);
                users.save(user);
                auditService.record(user.getId(), user.getUsername(), "LOGIN_MFA_FAILED", "SECURITY",
                        String.valueOf(user.getId()), "Invalid multi-factor authentication code", null);
                throw new BadCredentialsException("Invalid multi-factor authentication code");
            }
        }
        user.recordSuccessfulLogin(now);
        users.save(user);
        rateLimiter.reset(rateKey);
        BeboneUserDetails principal = userDetailsService.loadUserByUsername(user.getUsername());
        String accessToken = jwtService.generateAccessToken(principal);
        String refreshToken = refreshTokens.issue(user).rawToken();
        auditService.record(user.getId(), user.getUsername(), "LOGIN_SUCCESS", "SECURITY",
                String.valueOf(user.getId()), "User authenticated", null);
        return tokenResponse(accessToken, refreshToken, principal);
    }

    @Transactional
    public TokenResponse refresh(RefreshRequest request) {
        var stored = refreshTokens.requireValid(request.refreshToken());
        User user = stored.getUser();
        if (user.getStatus() != User.Status.ACTIVE) {
            throw new InvalidTokenException("Account is disabled");
        }
        BeboneUserDetails principal = userDetailsService.loadUserByUsername(user.getUsername());
        stored.revoke(OffsetDateTime.now(java.time.ZoneOffset.UTC));
        String accessToken = jwtService.generateAccessToken(principal);
        String newRefreshToken = refreshTokens.issue(user).rawToken();
        auditService.record(user.getId(), user.getUsername(), "TOKEN_REFRESH", "SECURITY",
                String.valueOf(user.getId()), "Access token refreshed", null);
        return tokenResponse(accessToken, newRefreshToken, principal);
    }

    @Transactional
    public void logout(String rawRefreshToken) {
        BeboneUserDetails principal = currentPrincipal();
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            refreshTokens.revoke(rawRefreshToken);
        }
        refreshTokens.revokeAllForUser(principal.userId());
        User user = users.findById(principal.userId()).orElseThrow();
        user.invalidateTokens();
        users.save(user);
        auditService.record(principal.userId(), principal.username(), "LOGOUT", "SECURITY",
                String.valueOf(principal.userId()), "Session tokens revoked", null);
    }

    public UserInfo me() {
        BeboneUserDetails principal = currentPrincipal();
        return UserInfo.from(principal, roleCodes(principal.userId()));
    }

    private TokenResponse tokenResponse(String accessToken, String refreshToken, BeboneUserDetails principal) {
        return new TokenResponse(accessToken, refreshToken, "Bearer",
                jwtService.accessTokenTtl().toSeconds(), jwtService.refreshTokenTtl().toSeconds(),
                UserInfo.from(principal, roleCodes(principal.userId())));
    }

    private List<String> roleCodes(Long userId) {
        return userRoles.findByUserId(userId).stream().map(r -> r.getRole().getCode()).distinct().toList();
    }

    private BeboneUserDetails currentPrincipal() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof BeboneUserDetails principal)) {
            throw new InvalidTokenException("Authentication required");
        }
        return principal;
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        return (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
    }
}
