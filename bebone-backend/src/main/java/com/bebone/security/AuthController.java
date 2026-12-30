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

    public AuthController(AuthService service) { this.service = service; }

    @PostMapping("/login")
    @Operation(summary = "Authenticate a named user and issue access and refresh tokens")
    public TokenResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return service.login(request, httpRequest);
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
