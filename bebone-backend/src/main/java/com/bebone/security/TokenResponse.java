package com.bebone.security;

public record TokenResponse(
    String accessToken,
    String refreshToken,
    String tokenType,
    long expiresInSeconds,
    long refreshExpiresInSeconds,
    UserInfo user
) {}
