package com.bmb.banking.auth;

import jakarta.validation.constraints.NotBlank;

public final class AuthDtos {
    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank String identity,
            @NotBlank String password) {
    }

    public record LoginResponse(String token, SessionUser user, java.time.Instant expiresAt) {
    }
}
