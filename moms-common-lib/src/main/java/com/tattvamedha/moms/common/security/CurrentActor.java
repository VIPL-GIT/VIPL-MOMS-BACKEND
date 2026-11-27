package com.tattvamedha.moms.common.security;

import java.util.Set;
import java.util.UUID;

/**
 * The authenticated principal as derived from a verified JWT. All tenant / hospital identifiers here come from the
 * signed token, never from client-supplied request data.
 */
public record CurrentActor(
        UUID userId,
        String username,
        UUID tenantId,
        UUID hospitalId,
        UUID departmentId,
        UUID staffId,
        UUID personId,
        boolean primeSuperAdmin,
        boolean serviceAccount,
        String sourceService,
        Set<String> roles,
        Set<String> authorities) {

    public boolean has(String authority) {
        return authorities.contains(authority);
    }

    public boolean hasAny(String... candidates) {
        for (String c : candidates) {
            if (authorities.contains(c)) {
                return true;
            }
        }
        return false;
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    /** Short identifier for audit trails: staff id when known, otherwise the user id. */
    public UUID auditId() {
        return userId;
    }
}
