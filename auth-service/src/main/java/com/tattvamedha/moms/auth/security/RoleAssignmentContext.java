package com.tattvamedha.moms.auth.security;

import java.util.Set;
import java.util.UUID;

/**
 * Immutable security context used when assigning scoped roles.
 *
 * <p>The context is extracted only from the authenticated JWT. Request payloads
 * must never be trusted to define the acting administrator's tenant or hospital.
 */
public record RoleAssignmentContext(
        UUID actorId,
        UUID organizationId,
        UUID hospitalId,
        boolean primeSuperAdmin,
        Set<String> authorities) {

    public RoleAssignmentContext {
        authorities = authorities == null ? Set.of() : Set.copyOf(authorities);
    }

    public boolean hasAuthority(String authority) {
        return authorities.contains(authority);
    }
}
