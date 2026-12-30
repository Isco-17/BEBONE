package com.bebone.security;

import com.bebone.users.RefreshToken;
import com.bebone.users.RefreshTokenRepository;
import com.bebone.users.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

@Service
public class RefreshTokenService {
    public record IssuedRefreshToken(String rawToken, RefreshToken entity) {}

    private final RefreshTokenRepository refreshTokens;
    private final JwtService jwtService;

    public RefreshTokenService(RefreshTokenRepository refreshTokens, JwtService jwtService) {
        this.refreshTokens = refreshTokens;
        this.jwtService = jwtService;
    }

    @Transactional
    public IssuedRefreshToken issue(User user) {
        String raw = jwtService.generateRefreshToken();
        RefreshToken saved = refreshTokens.save(new RefreshToken(
                jwtService.hashToken(raw), user, OffsetDateTime.now(java.time.ZoneOffset.UTC).plus(jwtService.refreshTokenTtl())));
        return new IssuedRefreshToken(raw, saved);
    }

    @Transactional(readOnly = true)
    public RefreshToken requireValid(String rawToken) {
        RefreshToken token = refreshTokens.findByTokenId(jwtService.hashToken(rawToken))
                .orElseThrow(() -> new InvalidTokenException("Invalid refresh token"));
        if (token.getRevokedAt() != null || token.getExpiresAt().isBefore(OffsetDateTime.now(java.time.ZoneOffset.UTC))) {
            throw new InvalidTokenException("Refresh token has expired or been revoked");
        }
        return token;
    }

    @Transactional
    public void revoke(String rawToken) {
        refreshTokens.findByTokenId(jwtService.hashToken(rawToken))
                .ifPresent(token -> token.revoke(OffsetDateTime.now(java.time.ZoneOffset.UTC)));
    }

    @Transactional
    public void revokeAllForUser(Long userId) {
        refreshTokens.findByUserId(userId).forEach(token -> token.revoke(OffsetDateTime.now(java.time.ZoneOffset.UTC)));
    }
}
