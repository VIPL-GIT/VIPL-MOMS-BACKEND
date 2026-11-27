package com.tattvamedha.moms.common.authz;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The effective permissions of one user in one hospital context, as resolved by auth-service from
 * PLATFORM DEFAULTS -> TENANT OVERRIDES -> HOSPITAL OVERRIDES -> role assignments.
 *
 * @param userId              the signed-in user
 * @param tenantId            organisation of the resolved context (null for platform users and patients)
 * @param hospitalId          hospital the permissions apply to (null = organisation-level context)
 * @param requestedHospitalId hospital the request asked for (X-Hospital-Id), or null
 * @param hospitalAuthorized  whether the user may work in {@code requestedHospitalId}; when false the permissions
 *                            are those of the user's default context and the request must be refused by scope checks
 * @param stamp               policy revision the set was computed from ({@code g<global>.t<tenant>.u<user>})
 * @param permissions         effective permission codes (hash-set lookups)
 * @param roles               codes of the roles that applied in this context
 * @param authorizedHospitals hospitals the user holds explicit assignments for (multi-hospital staff)
 * @param expiresAt           when a time-limited assignment starts or ends; the set must be recomputed then
 * @param active              false when the account is not active: no permissions are granted
 */
public record EffectiveAccess(
        UUID userId,
        UUID tenantId,
        UUID hospitalId,
        UUID requestedHospitalId,
        boolean hospitalAuthorized,
        String stamp,
        Set<String> permissions,
        Set<String> roles,
        List<UUID> authorizedHospitals,
        Instant expiresAt,
        boolean active) {

    public EffectiveAccess {
        permissions = permissions == null ? Set.of() : Set.copyOf(permissions);
        roles = roles == null ? Set.of() : Set.copyOf(roles);
        authorizedHospitals = authorizedHospitals == null ? List.of() : List.copyOf(authorizedHospitals);
    }

    public boolean has(String permission) {
        return permissions.contains(permission);
    }
}
