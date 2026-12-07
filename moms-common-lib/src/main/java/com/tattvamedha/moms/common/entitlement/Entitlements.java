package com.tattvamedha.moms.common.entitlement;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * What an organisation's subscription allows, as published by tenant-service.
 *
 * @param subscribed false when the organisation has no licensing subscription (then nothing is restricted here;
 *                   new hospitals still need a licence, which tenant-service enforces)
 * @param status     effective status: TRIAL, ACTIVE, GRACE_PERIOD, EXPIRED, SUSPENDED or CANCELLED
 * @param policy     after expiry: WARN_ONLY or RESTRICT_ADMIN
 * @param known      false when tenant-service could not be reached and nothing was cached (fail-open for care)
 */
public record Entitlements(UUID tenantId, boolean subscribed, String status, String policy, LocalDate endsOn,
                           LocalDate graceEndsOn, Set<String> features, boolean known) {

    public static Entitlements unknown(UUID tenantId) {
        return new Entitlements(tenantId, false, null, null, null, null, Set.of(), false);
    }

    public boolean has(String feature) {
        return !subscribed || features.contains(feature);
    }

    /** Administrative changes are paused (patient care never is). */
    public boolean restrictsAdministration() {
        if (!subscribed || "WARN_ONLY".equals(policy)) return false;
        return "EXPIRED".equals(status) || "SUSPENDED".equals(status) || "CANCELLED".equals(status);
    }
}
