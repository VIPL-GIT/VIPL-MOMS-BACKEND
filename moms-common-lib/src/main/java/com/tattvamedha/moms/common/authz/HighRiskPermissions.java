package com.tattvamedha.moms.common.authz;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Permissions that must never be granted from an unverified (possibly stale) permission set.
 *
 * <p>When the current policy cannot be confirmed - Redis is down and the cached set is more than two seconds old,
 * or auth-service is unreachable and a recent set is being reused - these permissions are withheld (fail closed)
 * while ordinary ones keep working for the bounded fallback window. Patterns: an exact code, a prefix ending in
 * {@code .*} ({@code access.policy.*}) or a suffix starting with {@code *.} ({@code *.delete}).
 */
public final class HighRiskPermissions {

    /** Permanent deletion, approvals and reversals, clinical signing, privilege and security administration. */
    public static final List<String> DEFAULTS = List.of(
            "*.delete", "*.archive",
            "access.policy.*", "auth.*", "platform.*", "hospital.user.*",
            "administration.staff.access.*", "administration.staff.leave.approve",
            "tenant.status.update", "tenant.configuration.manage", "tenant.subscription.manage",
            "hospital.status.update",
            "billing.refund.approve", "billing.payment.reverse", "billing.invoice.cancel", "billing.discount.approve",
            "admission.discharge.override-billing",
            "treatment.prescribe", "treatment.encounter.complete", "treatment.encounter.amend",
            "treatment.encounter.override",
            "laboratory.result.verify", "laboratory.result.self-verify",
            "radiology.report.verify", "radiology.report.self-verify", "hospital.report-verification.manage",
            "healthcare.consumer.merge", "healthcare.consumer.status.update",
            "audit.patient-access.read", "patient.history.view", "integration.fhir.read", "integration.manage");

    private final Set<String> exact = new LinkedHashSet<>();
    private final List<String> prefixes = new ArrayList<>();
    private final List<String> suffixes = new ArrayList<>();

    public HighRiskPermissions(Collection<String> patterns) {
        for (String raw : patterns) {
            String p = raw == null ? "" : raw.trim();
            if (p.isEmpty()) {
                continue;
            }
            if (p.endsWith(".*")) {
                prefixes.add(p.substring(0, p.length() - 1));
            } else if (p.startsWith("*.")) {
                suffixes.add(p.substring(1));
            } else {
                exact.add(p);
            }
        }
    }

    public boolean isHighRisk(String permission) {
        if (permission == null) {
            return false;
        }
        if (exact.contains(permission)) {
            return true;
        }
        for (String p : prefixes) {
            if (permission.startsWith(p)) {
                return true;
            }
        }
        for (String s : suffixes) {
            if (permission.endsWith(s)) {
                return true;
            }
        }
        return false;
    }

    public boolean anyHighRisk(Collection<String> permissions) {
        for (String p : permissions) {
            if (isHighRisk(p)) {
                return true;
            }
        }
        return false;
    }
}
