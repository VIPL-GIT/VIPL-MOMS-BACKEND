package com.tattvamedha.moms.auth.authz;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.auth.authz.PolicyModel.Decision;
import com.tattvamedha.moms.auth.authz.PolicyModel.Delegation;
import com.tattvamedha.moms.auth.authz.PolicyModel.GlobalPolicy;
import com.tattvamedha.moms.auth.authz.PolicyModel.Origin;
import com.tattvamedha.moms.auth.authz.PolicyModel.PermissionDef;
import com.tattvamedha.moms.auth.authz.PolicyModel.RoleDef;
import com.tattvamedha.moms.auth.authz.PolicyModel.TenantPolicy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** PLATFORM DEFAULTS -> TENANT OVERRIDES -> HOSPITAL OVERRIDES, multiple roles, protection and delegation. */
class PolicyEngineTest {

    final PermissionDef view = perm("appointment.view", false);
    final PermissionDef book = perm("appointment.book", false);
    final PermissionDef cancel = perm("appointment.cancel", false);
    final PermissionDef patientView = perm("patient.view", false);
    final PermissionDef platformOnly = perm("platform.user.manage", true);
    final PermissionDef refund = perm("billing.refund.approve", false);

    final RoleDef receptionist = role("RECEPTIONIST", false);
    final RoleDef cashier = role("CASHIER", false);
    final RoleDef locked = role("PLATFORM_ADMIN", true);

    final UUID tenantA = UUID.randomUUID();
    final UUID hospitalA1 = UUID.randomUUID();
    final UUID hospitalA2 = UUID.randomUUID();

    Map<UUID, Map<UUID, Decision>> defaults = new HashMap<>();
    Map<UUID, Delegation> tenantDelegation = new HashMap<>();
    Map<UUID, Delegation> hospitalDelegation = new HashMap<>();

    PolicyEngineTest() {
        put(defaults, receptionist, view, Decision.ALLOW);
        put(defaults, receptionist, book, Decision.ALLOW);
        put(defaults, receptionist, cancel, Decision.DENY);
        put(defaults, receptionist, patientView, Decision.ALLOW);
        put(defaults, cashier, refund, Decision.ALLOW);
        put(defaults, locked, platformOnly, Decision.ALLOW);
        for (PermissionDef p : List.of(view, book, cancel, patientView, refund)) {
            tenantDelegation.put(p.id(), new Delegation(true, true));
            hospitalDelegation.put(p.id(), new Delegation(true, true));
        }
    }

    @Test
    void platformDefaultsApplyWhenTheOrganisationHasNoOverride() {
        var r = evaluate(null, null, receptionist);
        assertThat(r.granted()).containsOnlyKeys("appointment.view", "appointment.book", "patient.view");
        assertThat(r.granted()).containsEntry("appointment.view", Origin.PLATFORM);
        // An absent default is not a grant.
        assertThat(evaluate(null, null, cashier).granted()).containsOnlyKeys("billing.refund.approve");
    }

    @Test
    void briefExampleTenantAllowHospitalInheritAndHospitalDeny() {
        TenantPolicy a = tenant(Map.of(receptionist.id(), Map.of(cancel.id(), Decision.ALLOW)),
                Map.of(hospitalA2, Map.of(receptionist.id(), Map.of(cancel.id(), Decision.DENY))), Map.of());
        assertThat(evaluate(a, hospitalA1, receptionist).granted()).containsEntry("appointment.cancel", Origin.TENANT);
        assertThat(evaluate(a, hospitalA2, receptionist).granted()).doesNotContainKey("appointment.cancel");
        // Hospital A2's decision does not leak to the organisation level or to A1.
        assertThat(evaluate(a, null, receptionist).granted()).containsKey("appointment.cancel");
    }

    @Test
    void overridesNeedDelegationAtEvaluationTime() {
        TenantPolicy a = tenant(Map.of(receptionist.id(), Map.of(cancel.id(), Decision.ALLOW)), Map.of(), Map.of());
        tenantDelegation.put(cancel.id(), new Delegation(false, true));   // delegation withdrawn later
        assertThat(evaluate(a, hospitalA1, receptionist).granted()).doesNotContainKey("appointment.cancel");
    }

    @Test
    void organisationLimitsNarrowWhatHospitalsMayDecide() {
        TenantPolicy limited = tenant(Map.of(), Map.of(hospitalA1, Map.of(receptionist.id(),
                Map.of(cancel.id(), Decision.ALLOW, book.id(), Decision.DENY))), Map.of(cancel.id(), new Delegation(false, true),
                book.id(), new Delegation(false, true)));
        var r = evaluate(limited, hospitalA1, receptionist);
        assertThat(r.granted()).doesNotContainKey("appointment.cancel");   // grant not allowed for hospitals
        assertThat(r.granted()).doesNotContainKey("appointment.book");     // deny still allowed
    }

    @Test
    void protectedPermissionsAndLockedRolesIgnoreOverrides() {
        tenantDelegation.put(platformOnly.id(), new Delegation(true, true));
        TenantPolicy a = tenant(Map.of(receptionist.id(), Map.of(platformOnly.id(), Decision.ALLOW),
                locked.id(), Map.of(platformOnly.id(), Decision.DENY)), Map.of(), Map.of());
        assertThat(evaluate(a, null, receptionist).granted()).doesNotContainKey("platform.user.manage");
        assertThat(evaluate(a, null, locked).granted()).containsKey("platform.user.manage");
    }

    @Test
    void multipleRolesCombineAdditively() {
        var r = evaluate(null, null, receptionist, cashier);
        assertThat(r.granted()).containsKeys("appointment.book", "billing.refund.approve");
        // A role's plain DENY does not remove a grant of another role ...
        put(defaults, cashier, book, Decision.DENY);
        assertThat(evaluate(null, null, receptionist, cashier).granted()).containsKey("appointment.book");
    }

    @Test
    void protectedDenyOnAnyRoleBeatsGrantsFromOtherRoles() {
        put(defaults, cashier, platformOnly, Decision.DENY);
        var r = evaluate(null, null, locked, cashier);
        assertThat(r.granted()).doesNotContainKey("platform.user.manage");
        assertThat(r.denied()).contains("platform.user.manage");
    }

    @Test
    void allRolesDenyAtAHospitalRemovesGrantsOfEveryRoleAndStaffGrantsThere() {
        TenantPolicy a = tenant(Map.of(), Map.of(hospitalA1, Map.of(PolicyModel.ALL_ROLES,
                Map.of(refund.id(), Decision.DENY))), Map.of());
        GlobalPolicy g = global();
        var here = PolicyEngine.evaluate(g, a, hospitalA1, List.of(cashier), Set.of("billing.refund.approve"));
        assertThat(here.granted()).doesNotContainKey("billing.refund.approve");
        var elsewhere = PolicyEngine.evaluate(g, a, hospitalA2, List.of(cashier), Set.of());
        assertThat(elsewhere.granted()).containsKey("billing.refund.approve");
    }

    @Test
    void staffGrantsAddPermissionsButNeverProtectedOnes() {
        GlobalPolicy g = global();
        var r = PolicyEngine.evaluate(g, null, null, List.of(), Set.of("billing.refund.approve", "platform.user.manage",
                "dashboard.read"));
        assertThat(r.granted()).containsKeys("billing.refund.approve", "dashboard.read");
        assertThat(r.granted()).doesNotContainKey("platform.user.manage");
        assertThat(r.granted().get("dashboard.read")).isEqualTo(Origin.STAFF_GRANT);
    }

    @Test
    void sameRoleDiffersPerHospitalWithoutCodeChanges() {
        UUID hospitalB = UUID.randomUUID();
        TenantPolicy a = tenant(Map.of(), Map.of(hospitalB, Map.of(receptionist.id(), Map.of(patientView.id(), Decision.DENY))),
                Map.of());
        assertThat(evaluate(a, hospitalA1, receptionist).granted()).containsKey("patient.view");
        assertThat(evaluate(a, hospitalB, receptionist).granted()).doesNotContainKey("patient.view");
    }

    @Test
    void largeCataloguesEvaluateQuickly() {
        Map<UUID, PermissionDef> perms = new HashMap<>();
        Map<String, PermissionDef> byCode = new HashMap<>();
        Map<UUID, Map<UUID, Decision>> defs = new HashMap<>();
        List<RoleDef> roles = new java.util.ArrayList<>();
        for (int r = 0; r < 10; r++) {
            roles.add(role("R" + r, false));
        }
        for (int i = 0; i < 500; i++) {
            PermissionDef p = perm("module" + (i % 25) + ".action" + i, i % 50 == 0);
            perms.put(p.id(), p);
            byCode.put(p.code(), p);
            for (RoleDef r : roles) {
                if ((i + r.code().hashCode()) % 3 == 0) {
                    defs.computeIfAbsent(r.id(), k -> new HashMap<>()).put(p.id(), Decision.ALLOW);
                }
            }
        }
        GlobalPolicy g = new GlobalPolicy(1, perms, byCode, Map.of(), defs, Map.of(), Map.of());
        long start = System.nanoTime();
        int n = 2000;
        for (int i = 0; i < n; i++) {
            PolicyEngine.evaluate(g, null, null, roles, Set.of());
        }
        double micros = (System.nanoTime() - start) / 1000.0 / n;
        System.out.printf("PolicyEngine: 500 permissions x 10 roles evaluated in %.1f us%n", micros);
        assertThat(micros).isLessThan(5_000);
    }

    // ------------------------------------------------------------------ helpers

    private PolicyEngine.Result evaluate(TenantPolicy tenant, UUID hospital, RoleDef... roles) {
        return PolicyEngine.evaluate(global(), tenant, hospital, List.of(roles), Set.of());
    }

    private GlobalPolicy global() {
        Map<UUID, PermissionDef> perms = new HashMap<>();
        Map<String, PermissionDef> byCode = new HashMap<>();
        for (PermissionDef p : List.of(view, book, cancel, patientView, platformOnly, refund)) {
            perms.put(p.id(), p);
            byCode.put(p.code(), p);
        }
        return new GlobalPolicy(1, perms, byCode, Map.of(), defaults, tenantDelegation, hospitalDelegation);
    }

    private TenantPolicy tenant(Map<UUID, Map<UUID, Decision>> tenantOverrides,
                                Map<UUID, Map<UUID, Map<UUID, Decision>>> hospitalOverrides,
                                Map<UUID, Delegation> limits) {
        return new TenantPolicy(tenantA, 1, tenantOverrides, hospitalOverrides, limits);
    }

    private static void put(Map<UUID, Map<UUID, Decision>> m, RoleDef r, PermissionDef p, Decision d) {
        m.computeIfAbsent(r.id(), k -> new HashMap<>()).put(p.id(), d);
    }

    private static PermissionDef perm(String code, boolean protectedPermission) {
        return new PermissionDef(UUID.randomUUID(), code, protectedPermission, true, "HOSPITAL", "M");
    }

    private static RoleDef role(String code, boolean locked) {
        return new RoleDef(UUID.randomUUID(), code, code, locked, true, null, null, "HOSPITAL");
    }
}
