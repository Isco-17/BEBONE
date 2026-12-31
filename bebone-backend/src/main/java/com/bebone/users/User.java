package com.bebone.users;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "users")
public class User {
    public enum Status { ACTIVE, DISABLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 80, unique = true)
    private String username;
    @Column(length = 160, unique = true)
    private String email;
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;
    @Column(name = "full_name", nullable = false, length = 160)
    private String fullName;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.ACTIVE;
    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts;
    @Column(name = "locked_until")
    private OffsetDateTime lockedUntil;
    @Column(name = "token_version", nullable = false)
    private long tokenVersion;
    @Column(name = "last_login_at")
    private OffsetDateTime lastLoginAt;
    @Column(name = "mfa_enabled", nullable = false)
    private boolean mfaEnabled;
    @Column(name = "mfa_secret", length = 64)
    private String mfaSecret;
    @Column(name = "mfa_pending_secret", length = 64)
    private String mfaPendingSecret;
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected User() {}

    public User(String username, String email, String passwordHash, String fullName) {
        this.username = username;
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        var now = OffsetDateTime.now(java.time.ZoneOffset.UTC);
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate void onUpdate() { this.updatedAt = OffsetDateTime.now(java.time.ZoneOffset.UTC); }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getFullName() { return fullName; }
    public Status getStatus() { return status; }
    public int getFailedLoginAttempts() { return failedLoginAttempts; }
    public OffsetDateTime getLockedUntil() { return lockedUntil; }
    public long getTokenVersion() { return tokenVersion; }
    public OffsetDateTime getLastLoginAt() { return lastLoginAt; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public boolean isMfaEnabled() { return mfaEnabled; }
    public String getMfaSecret() { return mfaSecret; }
    public String getMfaPendingSecret() { return mfaPendingSecret; }

    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public void setEmail(String email) { this.email = email; }

    public void startMfaEnrollment(String pendingSecret) { this.mfaPendingSecret = pendingSecret; }

    public void enableMfa() {
        this.mfaSecret = this.mfaPendingSecret;
        this.mfaPendingSecret = null;
        this.mfaEnabled = true;
    }

    public void disableMfa() {
        this.mfaEnabled = false;
        this.mfaSecret = null;
        this.mfaPendingSecret = null;
    }

    public void clearLockout() {
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
    }

    public void recordFailedLogin(int maxAttempts, int lockMinutes, OffsetDateTime now) {
        this.failedLoginAttempts++;
        if (this.failedLoginAttempts >= maxAttempts) {
            this.lockedUntil = now.plusMinutes(lockMinutes);
            this.failedLoginAttempts = 0;
        }
    }

    public void recordSuccessfulLogin(OffsetDateTime now) {
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
        this.lastLoginAt = now;
    }

    public void setStatus(Status status) {
        this.status = status;
        invalidateTokens();
        this.lockedUntil = null;
        this.failedLoginAttempts = 0;
    }

    public void invalidateTokens() {
        this.tokenVersion++;
    }
}
