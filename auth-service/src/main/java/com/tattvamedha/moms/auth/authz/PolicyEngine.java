package com.tattvamedha.moms.auth.authz;

import com.tattvamedha.moms.auth.authz.PolicyModel.Decision;
import com.tattvamedha.moms.auth.authz.PolicyModel.GlobalPolicy;
import com.tattvamedha.moms.auth.authz.PolicyModel.Origin;
import com.tattvamedha.moms.auth.authz.PolicyModel.PermissionDef;
import com.tattvamedha.moms.auth.authz.PolicyModel.RoleDef;
import com.tattvamedha.moms.auth.authz.PolicyModel.TenantPolicy;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure evaluation of PLATFORM DEFAULTS -> TENANT OVERRIDES -> HOSPITAL OVERRIDES for a set of roles.
 *
 * <p>Rules (documented in docs/RBAC.md and covered by PolicyEngineTest):
 * <ol>
 *   <li>Per role, the most specific applicable decision wins: hospital override, else organisation override,
 *       else the platform default. INHERIT is the absence of an override; an absent platform default means
 *       "not granted" (never an implicit ALLOW).</li>
 *   <li>An override applies only if the delegation rules allow that decision at that level. Delegation is checked
 *       when the override is saved and again at evaluation, so withdrawing delegation disables existing
 *       overrides immediately.</li>
 *   <li>Protected permissions and locked roles ignore every override.</li>
 *   <li>Roles combine additively: a permission is granted if any applicable role grants it.</li>
 *   <li>Absolute denials beat every grant from any role or staff grant: a platform DENY of a protected
 *       permission on any applicable role, and an "all roles" DENY at the organisation or hospital.</li>
 *   <li>Per-staff module grants (administration-service) add permissions but never protected ones.</li>
 * </ol>
 */
public final class PolicyEngine {

    private PolicyEngine() {
    }

    public record RoleDecision(Decision decision, Origin origin) {
        static final RoleDecision NONE = new RoleDecision(null, Origin.NONE);
    }

    public record Result(Map<String, Origin> granted, Set<String> denied) {
    }

    public static RoleDecision decide(GlobalPolicy global, TenantPolicy tenant, UUID hospitalId, RoleDef role,
                                      PermissionDef permission) {
        Decision d = global.defaults().getOrDefault(role.id(), Map.of()).get(permission.id());
        Origin origin = d == null ? Origin.NONE : Origin.PLATFORM;
        if (tenant != null && !permission.protectedPermission() && !role.policyLocked()) {
            Decision t = tenant.tenantOverrides().getOrDefault(role.id(), Map.of()).get(permission.id());
            if (t != null && global.tenantDelegation(permission.id()).allows(t)) {
                d = t;
                origin = Origin.TENANT;
            }
            if (hospitalId != null) {
                Decision h = tenant.hospital(hospitalId).getOrDefault(role.id(), Map.of()).get(permission.id());
                if (h != null && global.hospitalDelegation(permission.id(), tenant).allows(h)) {
                    d = h;
                    origin = Origin.HOSPITAL;
                }
            }
        }
        return d == null ? RoleDecision.NONE : new RoleDecision(d, origin);
    }

    /** Whether an "all roles" DENY at the organisation or hospital removes this permission. */
    public static Origin allRolesDenial(GlobalPolicy global, TenantPolicy tenant, UUID hospitalId,
                                        PermissionDef permission) {
        if (tenant == null || permission.protectedPermission()) {
            return null;
        }
        if (hospitalId != null) {
            Decision h = tenant.hospital(hospitalId).getOrDefault(PolicyModel.ALL_ROLES, Map.of()).get(permission.id());
            if (h == Decision.DENY && global.hospitalDelegation(permission.id(), tenant).deny()) {
                return Origin.HOSPITAL;
            }
        }
        Decision t = tenant.tenantOverrides().getOrDefault(PolicyModel.ALL_ROLES, Map.of()).get(permission.id());
        if (t == Decision.DENY && global.tenantDelegation(permission.id()).deny()) {
            return Origin.TENANT;
        }
        return null;
    }

    public static Result evaluate(GlobalPolicy global, TenantPolicy tenant, UUID hospitalId, Collection<RoleDef> roles,
                                  Collection<String> staffGrants) {
        Map<String, Origin> granted = new LinkedHashMap<>();
        Set<String> denied = new HashSet<>();
        for (RoleDef role : roles) {
            Set<UUID> candidates = new HashSet<>(global.defaults().getOrDefault(role.id(), Map.of()).keySet());
            if (tenant != null && !role.policyLocked()) {
                candidates.addAll(tenant.tenantOverrides().getOrDefault(role.id(), Map.of()).keySet());
                candidates.addAll(tenant.hospital(hospitalId).getOrDefault(role.id(), Map.of()).keySet());
            }
            for (UUID permissionId : candidates) {
                PermissionDef p = global.permissions().get(permissionId);
                if (p == null || !p.active()) {
                    continue;
                }
                RoleDecision rd = decide(global, tenant, hospitalId, role, p);
                if (rd.decision() == Decision.ALLOW) {
                    Origin previous = granted.get(p.code());
                    // Report the most specific origin when several roles grant the same permission.
                    if (previous == null || rd.origin().ordinal() > previous.ordinal()) {
                        granted.put(p.code(), rd.origin());
                    }
                } else if (rd.decision() == Decision.DENY && p.protectedPermission()) {
                    denied.add(p.code());
                }
            }
        }
        if (staffGrants != null) {
            for (String code : staffGrants) {
                PermissionDef p = global.byCode().get(code);
                if (p == null || (p.active() && !p.protectedPermission())) {
                    granted.putIfAbsent(code, Origin.STAFF_GRANT);
                }
            }
        }
        if (tenant != null) {
            for (String code : new HashSet<>(granted.keySet())) {
                PermissionDef p = global.byCode().get(code);
                if (p != null && allRolesDenial(global, tenant, hospitalId, p) != null) {
                    denied.add(code);
                }
            }
        }
        granted.keySet().removeAll(denied);
        return new Result(granted, denied);
    }

    /** Convenience for tests and previews. */
    public static Map<String, Origin> grantsOf(Result result) {
        return new HashMap<>(result.granted());
    }
}
