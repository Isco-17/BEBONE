package com.bebone.security;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
    @NotBlank String username,
    @NotBlank String password,
    String mfaCode
) {
    public LoginRequest(String username, String password) {
        this(username, password, null);
    }
}
