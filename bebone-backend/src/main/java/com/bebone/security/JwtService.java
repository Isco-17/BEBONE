package com.bebone.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {
    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private final SecretKey key;
    private final String issuer;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;
    private final SecureRandom secureRandom = new SecureRandom();

    public JwtService(
        @Value("${bebone.security.jwt-secret:}") String configuredSecret,
        @Value("${bebone.security.issuer:bebone}") String issuer,
        @Value("${bebone.security.access-token-ttl:PT15M}") Duration accessTokenTtl,
        @Value("${bebone.security.refresh-token-ttl:P7D}") Duration refreshTokenTtl,
        Environment environment
    ) {
        this.issuer = issuer;
        this.accessTokenTtl = accessTokenTtl;
        this.refreshTokenTtl = refreshTokenTtl;
        if (configuredSecret != null && configuredSecret.getBytes(StandardCharsets.UTF_8).length >= 32) {
            this.key = Keys.hmacShaKeyFor(configuredSecret.getBytes(StandardCharsets.UTF_8));
        } else if (isProductionProfile(environment)) {
            throw new IllegalStateException("BEBONE_JWT_SECRET must be set to at least 32 characters in production");
        } else {
            byte[] ephemeral = new byte[32];
            secureRandom.nextBytes(ephemeral);
            this.key = Keys.hmacShaKeyFor(ephemeral);
            log.warn("BEBONE_JWT_SECRET is not set; using an ephemeral signing key (tokens invalidate on restart)");
        }
    }

    private boolean isProductionProfile(Environment environment) {
        for (String profile : environment.getActiveProfiles()) {
            if ("prod".equalsIgnoreCase(profile) || "production".equalsIgnoreCase(profile)) return true;
        }
        return false;
    }

    public String generateAccessToken(BeboneUserDetails user) {
        Date now = new Date();
        return Jwts.builder()
                .issuer(issuer)
                .subject(user.username())
                .id(UUID.randomUUID().toString())
                .claim("tv", user.tokenVersion())
                .issuedAt(now)
                .expiration(new Date(now.getTime() + accessTokenTtl.toMillis()))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
    }

    public Jws<Claims> parseAccessToken(String token) {
        return Jwts.parser().verifyWith(key).requireIssuer(issuer).build().parseSignedClaims(token);
    }

    public String generateRefreshToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public Duration accessTokenTtl() { return accessTokenTtl; }

    public Duration refreshTokenTtl() { return refreshTokenTtl; }

    public String hashToken(String token) {
        try {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
