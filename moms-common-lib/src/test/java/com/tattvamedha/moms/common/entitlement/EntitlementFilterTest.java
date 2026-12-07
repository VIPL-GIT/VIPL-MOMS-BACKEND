package com.tattvamedha.moms.common.entitlement;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What the subscription allows, per request (RBAC is checked separately and is unchanged). */
class EntitlementFilterTest {

    private final UUID tenant = UUID.randomUUID();
    private final List<EntitlementRule> rules = EntitlementRule.parse(new String[] {
            "/api/v1/inventory/purchase-orders/**=INVENTORY:ADMIN", "/api/v1/reports/**=ADVANCED_ANALYTICS:GATED"});
    private final EntitlementFilter lab = new EntitlementFilter(null, rules, "LABORATORY", "CARE", List.of());

    private Entitlements sub(String status, String policy, String... features) {
        return new Entitlements(tenant, true, status, policy, LocalDate.now(), null, Set.of(features), true);
    }

    @Test
    void noSubscriptionRestrictsNothing() {
        assertThat(lab.refusal(Entitlements.unknown(tenant), "POST", "/api/v1/laboratory/orders", null)).isNull();
    }

    @Test
    void unpurchasedModuleRefusesNewWorkButKeepsRecordsReadable() {
        Entitlements e = sub("ACTIVE", "RESTRICT_ADMIN", "OPD_APPOINTMENTS");
        assertThat(lab.refusal(e, "POST", "/api/v1/laboratory/orders", null)).startsWith("FEATURE|");
        assertThat(lab.refusal(e, "GET", "/api/v1/laboratory/orders", null)).isNull();
    }

    @Test
    void expiryNeverStopsPatientCareButPausesAdministration() {
        Entitlements expired = sub("EXPIRED", "RESTRICT_ADMIN", "LABORATORY", "INVENTORY");
        assertThat(lab.refusal(expired, "POST", "/api/v1/laboratory/orders", null)).isNull();          // CARE
        assertThat(lab.refusal(expired, "POST", "/api/v1/inventory/purchase-orders", null)).startsWith("SUBSCRIPTION|"); // ADMIN
        assertThat(lab.refusal(expired, "GET", "/api/v1/inventory/purchase-orders", null)).isNull();  // reading continues
        // Warn-only policy: nothing paused.
        assertThat(lab.refusal(sub("EXPIRED", "WARN_ONLY", "INVENTORY"), "POST", "/api/v1/inventory/purchase-orders", null)).isNull();
        // Grace period and suspension: grace keeps working, suspension pauses administration.
        assertThat(lab.refusal(sub("GRACE_PERIOD", "RESTRICT_ADMIN", "INVENTORY"), "POST", "/api/v1/inventory/purchase-orders", null)).isNull();
        assertThat(lab.refusal(sub("SUSPENDED", "RESTRICT_ADMIN", "INVENTORY"), "POST", "/api/v1/inventory/purchase-orders", null)).startsWith("SUBSCRIPTION|");
    }

    @Test
    void gatedModulesAreClosedEvenForReading() {
        Entitlements e = sub("ACTIVE", "RESTRICT_ADMIN", "LABORATORY");
        assertThat(lab.refusal(e, "GET", "/api/v1/reports/summary", null)).startsWith("FEATURE|");
        assertThat(lab.refusal(sub("ACTIVE", "RESTRICT_ADMIN", "ADVANCED_ANALYTICS"), "GET", "/api/v1/reports/summary", null)).isNull();
    }

    @Test
    void staffAppNeedsItsFeature() {
        assertThat(lab.refusal(sub("ACTIVE", "RESTRICT_ADMIN", "LABORATORY"), "GET", "/api/v1/laboratory/orders", "MOMS Staff")).startsWith("FEATURE|");
        assertThat(lab.refusal(sub("ACTIVE", "RESTRICT_ADMIN", "LABORATORY", "STAFF_MOBILE_APP"), "GET", "/api/v1/laboratory/orders", "MOMS Staff")).isNull();
    }
}
