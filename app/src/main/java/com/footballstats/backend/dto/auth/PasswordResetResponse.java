package com.footballstats.backend.dto.auth;

import java.time.OffsetDateTime;

public class PasswordResetResponse {

    private Long userId;
    private String email;
    private OffsetDateTime expiresAt;

    public PasswordResetResponse(Long userId, String email, OffsetDateTime expiresAt) {
        this.userId = userId;
        this.email = email;
        this.expiresAt = expiresAt;
    }

    public Long getUserId() {
        return userId;
    }

    public String getEmail() {
        return email;
    }

    public OffsetDateTime getExpiresAt() {
        return expiresAt;
    }
}