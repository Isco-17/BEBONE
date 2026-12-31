package com.bebone.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;

public final class AuthDtos {
    private AuthDtos() {}

    public record MfaChallengeResponse(boolean mfaRequired, String message) {}

    public record MfaEnrollResponse(String secret, String otpauthUri, int digits, int periodSeconds) {}

    public record MfaCodeRequest(@NotBlank String code) {}

    public record MfaStatusResponse(boolean mfaEnabled, boolean enrollmentPending) {}

    public record PasswordForgotRequest(@NotBlank String usernameOrEmail) {}

    public record PasswordForgotResponse(String message, String resetToken, OffsetDateTime expiresAt) {}

    public record PasswordResetRequest(@NotBlank String token, @NotBlank String newPassword) {}

    public record ChangePasswordRequest(String currentPassword,
                                        @NotBlank @Size(min = 12, max = 72) String newPassword) {}

    public record MessageResponse(String message) {}
}
