package com.tattvamedha.moms.auth.authz;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Immutable inputs of the permission policy engine. */
public final class PolicyModel {

    private PolicyModel() {
    }

    /** Role key of overrides that apply to every role (stored as role_id NULL). */
    public static final UUID ALL_ROLES = new UUID(0L, 0L);

    public enum Decision { ALLOW, DENY }

    /** Where an effective decision came from. */
    public enum Origin { PLATFORM, TENANT, HOSPITAL, STAFF_GRANT, NONE }

    public record PermissionDef(UUID id, String code, boolean protectedPermission, boolean active, String scopeType,
                                String moduleCode) {
    }

    public record RoleDef(UUID id, String code, String name, boolean policyLocked, boolean active, UUID ownerTenantId,
                          UUID ownerHospitalId, String assignableScope) {
    }

    /** What a lower-level administrator may decide for one permission. */
    public record Delegation(boolean grant, boolean deny) {
        public static final Delegation NONE = new Delegation(false, false);

        public boolean allows(Decision d) {
            return d == Decision.ALLOW ? grant : deny;
        }

        public Delegation and(Delegation other) {
            return other == null ? this : new Delegation(grant && other.grant, deny && other.deny);
        }
    }

    /**
     * Global part of the policy (changes rarely; cached per global revision).
     *
     * @param defaults            role id -> permission id -> platform default decision
     * @param tenantDelegation    permission id -> what organisation administrators may decide
     * @param hospitalDelegation  permission id -> the most hospital administrators may ever decide
     */
    public record GlobalPolicy(long revision, Map<UUID, PermissionDef> permissions, Map<String, PermissionDef> byCode,
                               Map<UUID, RoleDef> roles, Map<UUID, Map<UUID, Decision>> defaults,
                               Map<UUID, Delegation> tenantDelegation, Map<UUID, Delegation> hospitalDelegation) {

        public Delegation tenantDelegation(UUID permissionId) {
            return tenantDelegation.getOrDefault(permissionId, Delegation.NONE);
        }

        public Delegation hospitalDelegation(UUID permissionId, TenantPolicy tenant) {
            Delegation platform = hospitalDelegation.getOrDefault(permissionId, Delegation.NONE);
            return tenant == null ? platform : platform.and(tenant.hospitalLimits().get(permissionId));
        }
    }

    /**
     * Policy of one organisation (cached per tenant revision).
     *
     * @param tenantOverrides   role id ({@link #ALL_ROLES} = all roles) -> permission id -> decision
     * @param hospitalOverrides hospital id -> role id ({@link #ALL_ROLES} = all roles) -> permission id -> decision
     * @param hospitalLimits    permission id -> the organisation's limit for its hospitals
     */
    public record TenantPolicy(UUID tenantId, long revision, Map<UUID, Map<UUID, Decision>> tenantOverrides,
                               Map<UUID, Map<UUID, Map<UUID, Decision>>> hospitalOverrides,
                               Map<UUID, Delegation> hospitalLimits) {

        public static TenantPolicy empty(UUID tenantId) {
            return new TenantPolicy(tenantId, 0, Map.of(), Map.of(), Map.of());
        }

        public Map<UUID, Map<UUID, Decision>> hospital(UUID hospitalId) {
            return hospitalId == null ? Map.of() : hospitalOverrides.getOrDefault(hospitalId, Map.of());
        }
    }

    public record Assignment(UUID roleId, UUID organizationId, UUID hospitalId, Instant effectiveFrom,
                             Instant effectiveUntil) {
    }

    /** Policy revisions of a scope (user part omitted). */
    public record Revisions(long global, long tenant, String stamp) {
    }

    /** Per-user data (cached per user revision). */
    public record UserData(UUID userId, long revision, boolean exists, boolean active, boolean prime, UUID organizationId,
                           UUID primaryHospitalId, List<Assignment> assignments, Set<String> staffGrants) {
    }
}
