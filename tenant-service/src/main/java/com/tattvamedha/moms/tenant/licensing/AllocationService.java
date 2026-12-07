package com.tattvamedha.moms.tenant.licensing;

import com.tattvamedha.moms.tenant.licensing.SubscriptionRows.Sub;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Giving hospitals their licences, and taking them back.
 *
 * <p>Concurrency: every allocation locks the organisation's subscription row ({@code SELECT ... FOR UPDATE}), so two
 * hospitals created at the same moment are handled one after the other and can never take more licences than were
 * bought. Unique indexes are the last guard: one licence per hospital, one open allocation per hospital, one
 * allocation per idempotency key (a retried request gets the same answer).
 */
@Service
public class AllocationService {

    private static final Logger log = LoggerFactory.getLogger(AllocationService.class);
    /** Hospital statuses that keep a licence in the legacy migration. CLOSED and ARCHIVED hospitals get none. */
    static final Set<String> LEGACY_LICENSED = Set.of("DRAFT", "PENDING_APPROVAL", "ACTIVE", "SUSPENDED");

    private final JdbcTemplate jdbc;
    private final SubscriptionRows rows;
    private final SubscriptionService subscriptions;
    private final PlanService plans;
    private final LicensingRecorder recorder;
    private final LicensingNotifier notifier;

    public AllocationService(JdbcTemplate jdbc, SubscriptionRows rows, SubscriptionService subscriptions, PlanService plans,
                             LicensingRecorder recorder, LicensingNotifier notifier) {
        this.jdbc = jdbc;
        this.rows = rows;
        this.subscriptions = subscriptions;
        this.plans = plans;
        this.recorder = recorder;
        this.notifier = notifier;
    }

    public record Allocation(UUID allocationId, UUID licenseId, int licenseNumber, UUID subscriptionId, UUID hospitalId, boolean created) {
    }

    @Transactional
    public Allocation allocate(UUID tenantId, UUID hospitalId, String hospitalName, String idempotencyKey, LicensingActor actor) {
        if (tenantId == null || hospitalId == null) throw LicensingErrors.invalid("VALIDATION_FAILED", "Organisation and hospital are required.");
        String key = idempotencyKey == null || idempotencyKey.isBlank() ? "hospital-" + hospitalId : idempotencyKey.trim();
        // Same request again (a retry): same answer.
        List<Allocation> again = existing("a.idempotency_key = ? AND a.released_at IS NULL", key);
        if (!again.isEmpty()) return again.get(0);
        Integer releasedSameKey = jdbc.queryForObject("SELECT count(*) FROM hospital_license_allocations WHERE idempotency_key = ?", Integer.class, key);
        if (releasedSameKey != null && releasedSameKey > 0) {
            throw LicensingErrors.conflict("ALLOCATION_RELEASED", "This licence request was already completed and later released. Send a new request.");
        }
        Sub s = rows.current(tenantId, true).orElseThrow(() -> LicensingErrors.conflict("NO_SUBSCRIPTION",
                "Your organisation has no hospital licence subscription yet. Please contact your service provider."));
        String effective = s.effectiveStatus(SubscriptionService.today());
        if (!SubscriptionLifecycle.allowsAllocation(effective)) {
            throw LicensingErrors.conflict("SUBSCRIPTION_NOT_ACTIVE", switch (effective) {
                case "GRACE_PERIOD" -> "Your organisation's subscription ended on " + s.endsOn()
                        + ". New hospitals cannot be created or reactivated until it is renewed. Please contact your service provider.";
                case "SUSPENDED" -> "Your organisation's subscription is suspended. New hospitals cannot be created or reactivated. Please contact your service provider.";
                default -> "Your organisation's subscription has expired. New hospitals cannot be created or reactivated until it is renewed. Please contact your service provider.";
            });
        }
        // A hospital that already holds a licence keeps it (for example a reactivation), once the subscription is confirmed in force.
        List<Allocation> held = existing("a.hospital_id = ? AND a.released_at IS NULL", hospitalId);
        if (!held.isEmpty()) {
            if (!held.get(0).subscriptionId().equals(s.id())) {
                throw LicensingErrors.conflict("LICENSE_OTHER_SUBSCRIPTION", "This hospital holds a licence of another subscription.");
            }
            return held.get(0);
        }
        List<Map<String, Object>> free = jdbc.queryForList("""
                SELECT id, license_number FROM subscription_hospital_licenses
                WHERE subscription_id = ? AND status = 'AVAILABLE' ORDER BY license_number LIMIT 1 FOR UPDATE""", s.id());
        if (free.isEmpty()) {
            log.info("Hospital licence refused, all in use tenantId={} purchased={}", tenantId, s.purchased());
            throw LicensingErrors.conflict("LICENSES_EXHAUSTED", SubscriptionLifecycle.exhaustedMessage(s.purchased()));
        }
        UUID licenseId = (UUID) free.get(0).get("id");
        int number = (Integer) free.get(0).get("license_number");
        jdbc.update("""
                UPDATE subscription_hospital_licenses SET status = 'ALLOCATED', hospital_id = ?, allocated_at = now(), updated_at = now(), version = version + 1
                WHERE id = ?""", hospitalId, licenseId);
        UUID allocationId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO hospital_license_allocations (id, tenant_id, subscription_id, license_id, hospital_id, hospital_name, idempotency_key,
                    allocated_at, allocated_by, allocated_by_name)
                VALUES (?, ?, ?, ?, ?, ?, ?, now(), ?, ?)""",
                allocationId, tenantId, s.id(), licenseId, hospitalId, LicensingRecorder.trim(hospitalName, 250), key, actor.userId(),
                LicensingRecorder.trim(actor.name(), 200));
        recorder.status(tenantId, "LICENSE", licenseId, "AVAILABLE", "ALLOCATED", "Allocated to " + hospitalName, actor);
        int allocated = rows.allocated(s.id());
        recorder.transaction(tenantId, s.id(), "ALLOCATED", allocated - 1, allocated, hospitalId, null,
                "Licence " + number + " allocated to " + hospitalName, actor);
        recorder.changed(tenantId);
        notifier.notifyOrganisation(tenantId, "allocated-" + allocationId, "Hospital licence allocated",
                "A hospital licence was allocated to " + hospitalName + ". " + (s.purchased() - allocated) + " of " + s.purchased() + " licences remain.");
        if (allocated >= s.purchased()) {
            notifier.notifyOrganisation(tenantId, "capacity-full-" + allocationId, "All hospital licences are in use",
                    SubscriptionLifecycle.exhaustedMessage(s.purchased()));
        }
        return new Allocation(allocationId, licenseId, number, s.id(), hospitalId, true);
    }

    private List<Allocation> existing(String where, Object arg) {
        return jdbc.query("""
                SELECT a.id, a.license_id, l.license_number, a.subscription_id, a.hospital_id FROM hospital_license_allocations a
                JOIN subscription_hospital_licenses l ON l.id = a.license_id
                """ + " WHERE " + where,
                (rs, i) -> new Allocation(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), rs.getObject(4, UUID.class),
                        rs.getObject(5, UUID.class), false), arg);
    }

    /**
     * Gives the hospital's licence back. {@code kind}: RELEASED (an authorised release of a closed or archived hospital,
     * checked by hospital-service), COMPENSATED (the hospital was not created after all) or REVOKED (platform
     * administrator). The allocation record is kept.
     */
    @Transactional
    public boolean release(UUID tenantId, UUID hospitalId, String kind, String reason, LicensingActor actor) {
        if (reason == null || reason.isBlank()) throw LicensingErrors.invalid("REASON_REQUIRED", "Enter a reason.");
        List<Map<String, Object>> open = jdbc.queryForList("""
                SELECT a.id, a.license_id, a.subscription_id, a.hospital_name, l.license_number FROM hospital_license_allocations a
                JOIN subscription_hospital_licenses l ON l.id = a.license_id
                WHERE a.tenant_id = ? AND a.hospital_id = ? AND a.released_at IS NULL""", tenantId, hospitalId);
        if (open.isEmpty()) return false;
        Map<String, Object> a = open.get(0);
        UUID subscriptionId = (UUID) a.get("subscription_id");
        rows.require(subscriptionId, true);
        jdbc.update("""
                UPDATE hospital_license_allocations SET released_at = now(), released_by = ?, released_by_name = ?, release_reason = ? WHERE id = ?""",
                actor.userId(), LicensingRecorder.trim(actor.name(), 200), LicensingRecorder.trim(kind + ": " + reason.trim(), 500), a.get("id"));
        jdbc.update("""
                UPDATE subscription_hospital_licenses SET status = 'AVAILABLE', hospital_id = NULL, allocated_at = NULL, updated_at = now(),
                    version = version + 1 WHERE id = ?""", a.get("license_id"));
        recorder.status(tenantId, "LICENSE", (UUID) a.get("license_id"), "ALLOCATED", "AVAILABLE", kind + ": " + reason, actor);
        int allocated = rows.allocated(subscriptionId);
        recorder.transaction(tenantId, subscriptionId, kind, allocated + 1, allocated, hospitalId, null,
                "Licence " + a.get("license_number") + " released from " + a.get("hospital_name") + ": " + reason.trim(), actor);
        recorder.changed(tenantId);
        if (!"COMPENSATED".equals(kind)) {
            notifier.notifyOrganisation(tenantId, "released-" + a.get("id"), "Hospital licence released",
                    "The licence of " + a.get("hospital_name") + " was released (" + reason.trim() + "). It can be used for another hospital.");
        }
        return true;
    }

    @Transactional
    public void revokeAllocation(UUID allocationId, String reason, LicensingActor actor) {
        List<Map<String, Object>> a = jdbc.queryForList("SELECT tenant_id, hospital_id FROM hospital_license_allocations WHERE id = ? AND released_at IS NULL",
                allocationId);
        if (a.isEmpty()) throw LicensingErrors.notFound("ALLOCATION_NOT_FOUND", "No current allocation found.");
        release((UUID) a.get(0).get("tenant_id"), (UUID) a.get(0).get("hospital_id"), "REVOKED", reason, actor);
    }

    public record Holding(boolean licensed, UUID allocationId, Integer licenseNumber, String licenseStatus, String subscriptionStatus) {
    }

    @Transactional(readOnly = true)
    public Holding holding(UUID tenantId, UUID hospitalId) {
        List<Holding> h = jdbc.query("""
                SELECT a.id, l.license_number, l.status, s.status, s.trial, s.ends_on, s.grace_days FROM hospital_license_allocations a
                JOIN subscription_hospital_licenses l ON l.id = a.license_id JOIN tenant_subscriptions s ON s.id = a.subscription_id
                WHERE a.tenant_id = ? AND a.hospital_id = ? AND a.released_at IS NULL""",
                (rs, i) -> new Holding(true, rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3),
                        SubscriptionLifecycle.effectiveStatus(rs.getString(4), rs.getBoolean(5), rs.getObject(6, LocalDate.class), rs.getInt(7),
                                SubscriptionService.today())), tenantId, hospitalId);
        return h.isEmpty() ? new Holding(false, null, null, null, null) : h.get(0);
    }

    // ------------------------------------------------------------------ legacy migration

    public record LegacyHospital(UUID hospitalId, String name, String status) {
    }

    public record LegacyResult(UUID tenantId, String outcome, UUID subscriptionId, int licensed, int skipped) {
    }

    /**
     * One-time licensing of an organisation that existed before licensing (called by hospital-service at start-up with
     * the organisation's hospitals). Never runs twice for an organisation, and never for one that already has a
     * subscription. Licences = hospitals that are not closed or archived; no spare licences; Legacy plan with all
     * features for {@code legacy_term_months}.
     */
    @Transactional
    public LegacyResult legacyMigrate(UUID tenantId, List<LegacyHospital> hospitals) {
        jdbc.queryForList("SELECT id FROM tenants WHERE id = ? FOR UPDATE", UUID.class, tenantId);
        Integer known = jdbc.queryForObject("SELECT count(*) FROM tenants WHERE id = ?", Integer.class, tenantId);
        if (known == null || known == 0) return new LegacyResult(tenantId, "UNKNOWN_ORGANISATION", null, 0, hospitals.size());
        Integer done = jdbc.queryForObject("SELECT count(*) FROM licensing_migration_runs WHERE tenant_id = ?", Integer.class, tenantId);
        if (done != null && done > 0) return new LegacyResult(tenantId, "ALREADY_MIGRATED", null, 0, hospitals.size());
        if (rows.current(tenantId, false).isPresent()) return new LegacyResult(tenantId, "HAS_SUBSCRIPTION", null, 0, hospitals.size());
        List<LegacyHospital> eligible = new ArrayList<>();
        for (LegacyHospital h : hospitals) if (LEGACY_LICENSED.contains(h.status())) eligible.add(h);
        int months = Integer.parseInt(subscriptions.settings().getOrDefault("legacy_term_months", "12"));
        LocalDate today = SubscriptionService.today();
        UUID legacyPlan = jdbc.queryForObject("SELECT id FROM subscription_plans WHERE plan_code = 'LEGACY'", UUID.class);
        // The Legacy plan is not offered for new sales (inactive); assign it directly here.
        LicensingActor actor = LicensingActor.SYSTEM;
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO tenant_subscriptions (id, tenant_id, plan_code, plan_name, status, starts_on, ends_on, maximum_hospitals, auto_renew, notes,
                    licensing_managed, plan_id, purchased_licenses, billing_period, trial, grace_days, after_expiry_policy, price_per_hospital,
                    base_price, currency, tax_percent, discount_percent, legacy, created_at, updated_at, version)
                SELECT ?, ?, plan_code, plan_name, 'ACTIVE', ?, ?, ?, FALSE, ?, TRUE, id, ?, billing_period, FALSE, grace_days, after_expiry_policy,
                       0, 0, currency, 0, 0, TRUE, now(), now(), 0
                FROM subscription_plans WHERE id = ?""",
                id, tenantId, today, today.plusMonths(months).minusDays(1), eligible.size(),
                "Created automatically when hospital licensing was introduced: one licence for each of the " + eligible.size()
                        + " existing hospitals.", eligible.size(), legacyPlan);
        for (int i = 1; i <= eligible.size(); i++) {
            jdbc.update("""
                    INSERT INTO subscription_hospital_licenses (id, tenant_id, subscription_id, license_number, status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, 'AVAILABLE', now(), now())""", UUID.randomUUID(), tenantId, id, i);
        }
        for (String f : plans.planFeatures(legacyPlan)) {
            jdbc.update("INSERT INTO organisation_subscription_features (id, subscription_id, tenant_id, feature_code, created_at) VALUES (?, ?, ?, ?, now())",
                    UUID.randomUUID(), id, tenantId, f);
        }
        recorder.status(tenantId, "SUBSCRIPTION", id, null, "ACTIVE", "Legacy migration", actor);
        recorder.transaction(tenantId, id, "LEGACY_MIGRATED", 0, eligible.size(), null, null,
                "Legacy subscription for " + months + " months: " + eligible.size() + " licences for existing hospitals ("
                        + (hospitals.size() - eligible.size()) + " closed or archived hospitals not licensed)", actor);
        jdbc.update("INSERT INTO licensing_migration_runs (tenant_id, subscription_id, hospitals, migrated_at) VALUES (?, ?, ?, now())",
                tenantId, id, eligible.size());
        for (LegacyHospital h : eligible) {
            allocate(tenantId, h.hospitalId(), h.name(), "legacy-" + h.hospitalId(), actor);
        }
        notifier.notifyOrganisation(tenantId, "legacy-" + id, "Hospital licences introduced",
                "Hospital licensing is now in use. Your organisation received a Legacy subscription with one licence for each of your "
                        + eligible.size() + " hospitals, valid until " + today.plusMonths(months).minusDays(1)
                        + ". Your service provider will agree a regular plan with you before then.");
        log.info("Legacy licensing tenantId={} licensed={} skipped={}", tenantId, eligible.size(), hospitals.size() - eligible.size());
        return new LegacyResult(tenantId, "MIGRATED", id, eligible.size(), hospitals.size() - eligible.size());
    }

    /** Undo the legacy licensing of one organisation (its hospitals keep running; new hospitals need a subscription). */
    @Transactional
    public void rollbackLegacy(UUID tenantId, String reason, LicensingActor actor) {
        if (reason == null || reason.isBlank()) throw LicensingErrors.invalid("REASON_REQUIRED", "Enter a reason.");
        List<Map<String, Object>> run = jdbc.queryForList("SELECT subscription_id, rolled_back_at FROM licensing_migration_runs WHERE tenant_id = ? FOR UPDATE", tenantId);
        if (run.isEmpty()) throw LicensingErrors.notFound("NOT_MIGRATED", "This organisation was not licensed by the legacy migration.");
        if (run.get(0).get("rolled_back_at") != null) throw LicensingErrors.conflict("ALREADY_ROLLED_BACK", "Already rolled back.");
        UUID sub = (UUID) run.get(0).get("subscription_id");
        Sub s = rows.require(sub, true);
        if (!s.legacy()) throw LicensingErrors.conflict("NOT_LEGACY", "The organisation's subscription was changed after the migration; cancel it instead.");
        for (UUID hospital : jdbc.queryForList("SELECT hospital_id FROM hospital_license_allocations WHERE subscription_id = ? AND released_at IS NULL",
                UUID.class, sub)) {
            release(tenantId, hospital, "REVOKED", "Legacy migration rolled back: " + reason.trim(), actor);
        }
        subscriptions.cancel(sub, "Legacy migration rolled back: " + reason.trim(), actor);
        jdbc.update("UPDATE licensing_migration_runs SET rolled_back_at = now(), rolled_back_by = ?, rollback_reason = ? WHERE tenant_id = ?",
                actor.userId(), LicensingRecorder.trim(reason, 500), tenantId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> migrationRuns() {
        return jdbc.query("""
                SELECT r.tenant_id, t.tenant_name, r.subscription_id, r.hospitals, r.migrated_at, r.rolled_back_at, r.rollback_reason,
                       (SELECT count(*) FROM hospital_license_allocations a WHERE a.subscription_id = r.subscription_id AND a.released_at IS NULL)
                FROM licensing_migration_runs r JOIN tenants t ON t.id = r.tenant_id ORDER BY r.migrated_at DESC""",
                (rs, i) -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("tenantId", rs.getObject(1, UUID.class));
                    m.put("organisation", rs.getString(2));
                    m.put("subscriptionId", rs.getObject(3, UUID.class));
                    m.put("hospitalsLicensed", rs.getInt(4));
                    m.put("migratedAt", rs.getTimestamp(5).toInstant());
                    m.put("rolledBackAt", rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant());
                    m.put("rollbackReason", rs.getString(7));
                    m.put("currentAllocations", rs.getInt(8));
                    return m;
                });
    }
}
