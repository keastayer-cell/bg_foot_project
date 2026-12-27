package com.footballstats.backend.security;

import org.springframework.security.core.context.SecurityContextHolder;

/** Public DTOs only. Team-scoped access is checked by the team services. */
public final class StaffFields {
    private StaffFields() {}

    public static <T> T staffOnly(T value) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) return null;
        return auth.getAuthorities().stream().anyMatch(grant ->
            "ROLE_SUPER_ADMIN".equals(grant.getAuthority()) || "ROLE_REFEREE".equals(grant.getAuthority()))
            ? value : null;
    }
}
