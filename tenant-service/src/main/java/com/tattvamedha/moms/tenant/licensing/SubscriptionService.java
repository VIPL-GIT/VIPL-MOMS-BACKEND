package com.tattvamedha.moms.tenant.licensing;

import com.tattvamedha.moms.tenant.licensing.SubscriptionRows.Sub;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Organisation subscriptions: assign, change licence quantity, renew or upgrade, suspend, reactivate, cancel,
 * terms, features, payments, licence requests and the daily status job. Platform administrators only (organisation
 * administrators can only read and ask). Every change locks the subscription row, is written to the licensing history
 * and refreshes the organisation's entitlements everywhere.
 */
@Service
public class SubscriptionService {

    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;
    private final SubscriptionRows rows;
    private final PlanService plans;
    private final LicensingRecorder recorder;
    private final LicensingNotifier notifier;

    public SubscriptionService(JdbcTemplate jdbc, SubscriptionRows rows, PlanService plans, LicensingRecorder recorder, LicensingNotifier notifier) {
        this.jdbc = jdbc;
        this.rows = rows;
        this.plans = plans;
        this.recorder = recorder;
        this.notifier = notifier;
    }

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    public record CreateRequest(UUID tenantId, UUID planId, Integer licenses, LocalDate startsOn, LocalDate endsOn, Boolean trial,
                                String billingPeriod, Integer customPeriodDays, BigDecimal pricePerHospital, BigDecimal basePrice,
                                String currency, BigDecimal taxPercent, BigDecimal discountPercent, Integer graceDays,
                                String afterExpiryPolicy, String purchaseReference, Boolean autoRenew, String notes, List<String> features) {
    }

    public record PaymentRequest(BigDecimal amount, BigDecimal taxAmount, String currency, LocalDate paidOn, String paymentMethod,
                                 String paymentReference, String invoiceReference, String note) {
    }

    public record RenewRequest(LocalDate endsOn, Integer periods, UUID planId, Integer licenses, PaymentRequest payment, String note) {
    }

    public record TermsRequest(LocalDate endsOn, Integer graceDays, String afterExpiryPolicy, BigDecimal pricePerHospital,
                               BigDecimal basePrice, String currency, BigDecimal taxPercent, BigDecimal discountPercent,
                               String purchaseReference, Boolean autoRenew, String notes, String reason) {
    }

    // ------------------------------------------------------------------ assign

    @Transactional
    public UUID create(CreateRequest r, LicensingActor actor) {
        if (r.tenantId() == null || r.planId() == null) throw LicensingErrors.invalid("VALIDATION_FAILED", "Choose the organisation and the plan.");
        Integer tenant = jdbc.queryForObject("SELECT count(*) FROM tenants WHERE id = ? AND NOT deleted", Integer.class, r.tenantId());
        if (tenant == null || tenant == 0) throw LicensingErrors.notFound("TENANT_NOT_FOUND", "Organisation not found.");
        // Serialise per organisation: the partial unique index is the final guard against two current subscriptions.
        jdbc.queryForList("SELECT id FROM tenants WHERE id = ? FOR UPDATE", UUID.class, r.tenantId());
        if (rows.current(r.tenantId(), false).isPresent()) {
            throw LicensingErrors.conflict("SUBSCRIPTION_EXISTS",
                    "This organisation already has a subscription. Renew, upgrade or change its licences instead.");
        }
        PlanService.Plan plan = plans.plan(r.planId());
        if (!plan.active()) throw LicensingErrors.invalid("PLAN_INACTIVE", "This plan is no longer offered. Choose another plan.");
        int licenses = r.licenses() == null ? plan.defaultHospitalLicenses() : r.licenses();
        if (licenses < 0 || licenses > 10000) throw LicensingErrors.invalid("VALIDATION_FAILED", "Hospital licences must be 0-10000.");
        String period = r.billingPeriod() == null || r.billingPeriod().isBlank() ? plan.billingPeriod() : r.billingPeriod().trim().toUpperCase(Locale.ROOT);
        if (!SubscriptionLifecycle.PERIODS.contains(period)) throw LicensingErrors.invalid("VALIDATION_FAILED", "Unknown billing period.");
        Integer customDays = "CUSTOM".equals(period) ? (r.customPeriodDays() != null ? r.customPeriodDays() : plan.customPeriodDays()) : null;
        boolean trial = Boolean.TRUE.equals(r.trial());
        LocalDate starts = r.startsOn() == null ? today() : r.startsOn();
        LocalDate ends = r.endsOn();
        if (ends == null) {
            ends = trial ? starts.plusDays(Math.max(plan.trialDays(), 1) - 1L) : SubscriptionLifecycle.periodEnd(starts, period, customDays);
        }
        if (ends.isBefore(starts)) throw LicensingErrors.invalid("VALIDATION_FAILED", "The end date must be on or after the start date.");
        int grace = r.graceDays() == null ? plan.graceDays() : r.graceDays();
        String policy = r.afterExpiryPolicy() == null ? plan.afterExpiryPolicy() : r.afterExpiryPolicy();
        checkTerms(grace, policy, r.discountPercent(), r.taxPercent());
        UUID id = UUID.randomUUID();
        String status = trial ? "TRIAL" : "ACTIVE";
        jdbc.update("""
                INSERT INTO tenant_subscriptions (id, tenant_id, plan_code, plan_name, status, starts_on, ends_on, maximum_hospitals, auto_renew, notes,
                    licensing_managed, plan_id, purchased_licenses, billing_period, custom_period_days, trial, grace_days, after_expiry_policy,
                    price_per_hospital, base_price, currency, tax_percent, discount_percent, purchase_reference, legacy,
                    created_at, updated_at, created_by, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, TRUE, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), ?, 0)""",
                id, r.tenantId(), plan.planCode(), plan.planName(), status, starts, ends, licenses, Boolean.TRUE.equals(r.autoRenew()),
                LicensingRecorder.trim(r.notes(), 1000), plan.id(), licenses, period, customDays, trial, grace, policy,
                PlanService.money(r.pricePerHospital() == null ? plan.pricePerHospital() : r.pricePerHospital()),
                PlanService.money(r.basePrice() == null ? plan.basePrice() : r.basePrice()),
                PlanService.currency(r.currency() == null ? plan.currency() : r.currency()),
                PlanService.money(r.taxPercent() == null ? plan.taxPercent() : r.taxPercent()), PlanService.money(r.discountPercent()),
                LicensingRecorder.trim(r.purchaseReference(), 120), "LEGACY".equals(plan.planCode()), actor.userId());
        addSeats(r.tenantId(), id, 0, licenses);
        setSubscriptionFeatures(id, r.tenantId(), r.features() == null ? plan.features() : PlanService.list(plans.checkFeatures(r.features())), actor);
        recorder.status(r.tenantId(), "SUBSCRIPTION", id, null, status, "Subscription assigned", actor);
        recorder.transaction(r.tenantId(), id, "SUBSCRIPTION_CREATED", 0, licenses, null, r.purchaseReference(),
                plan.planName() + (trial ? " (trial)" : "") + ", " + starts + " to " + ends, actor);
        recorder.changed(r.tenantId());
        notifier.notifyOrganisation(r.tenantId(), "activated-" + id, "Subscription activated",
                "Your " + plan.planName() + (trial ? " trial" : "") + " subscription is active from " + starts + " to " + ends + " with "
                        + licenses + " hospital licence" + (licenses == 1 ? "" : "s") + ".");
        return id;
    }

    // ------------------------------------------------------------------ licence quantity

    @Transactional
    public void changeLicenses(UUID id, int newQuantity, String reason, String reference, LicensingActor actor) {
        Sub s = rows.require(id, true);
        if ("CANCELLED".equals(s.storedStatus())) throw LicensingErrors.conflict("SUBSCRIPTION_CANCELLED", "This subscription is cancelled.");
        requireReason(reason);
        applyQuantity(s, newQuantity, reason, reference, actor);
    }

    private void applyQuantity(Sub s, int newQuantity, String reason, String reference, LicensingActor actor) {
        if (newQuantity < 0 || newQuantity > 10000) throw LicensingErrors.invalid("VALIDATION_FAILED", "Hospital licences must be 0-10000.");
        if (newQuantity == s.purchased()) return;
        int allocated = rows.allocated(s.id());
        if (newQuantity < allocated) {
            throw LicensingErrors.conflict("LICENSES_IN_USE", allocated + " licence" + (allocated == 1 ? " is" : "s are")
                    + " allocated to hospitals. Release the licences of closed or archived hospitals before reducing below " + allocated + ".");
        }
        if (newQuantity > s.purchased()) {
            Integer max = jdbc.queryForObject("SELECT coalesce(max(license_number), 0) FROM subscription_hospital_licenses WHERE subscription_id = ?",
                    Integer.class, s.id());
            addSeats(s.tenantId(), s.id(), max == null ? 0 : max, newQuantity - s.purchased());
        } else {
            List<UUID> revoked = jdbc.queryForList("""
                    UPDATE subscription_hospital_licenses SET status = 'REVOKED', updated_at = now(), version = version + 1
                    WHERE id IN (SELECT id FROM subscription_hospital_licenses WHERE subscription_id = ? AND status = 'AVAILABLE'
                                 ORDER BY license_number DESC LIMIT ? FOR UPDATE)
                    RETURNING id""", UUID.class, s.id(), s.purchased() - newQuantity);
            for (UUID l : revoked) recorder.status(s.tenantId(), "LICENSE", l, "AVAILABLE", "REVOKED", reason, actor);
        }
        jdbc.update("UPDATE tenant_subscriptions SET purchased_licenses = ?, maximum_hospitals = ?, updated_at = now(), updated_by = ?, version = version + 1 WHERE id = ?",
                newQuantity, newQuantity, actor.userId(), s.id());
        String type = newQuantity > s.purchased() ? "LICENSES_INCREASED" : "LICENSES_DECREASED";
        recorder.transaction(s.tenantId(), s.id(), type, s.purchased(), newQuantity, null, reference, reason, actor);
        recorder.changed(s.tenantId());
        notifier.notifyOrganisation(s.tenantId(), "quantity-" + s.id() + "-" + System.currentTimeMillis(), "Hospital licences changed",
                "Your organisation now has " + newQuantity + " hospital licence" + (newQuantity == 1 ? "" : "s") + " (was " + s.purchased()
                        + "). " + (newQuantity - allocated) + " available for new hospitals.");
    }

    private void addSeats(UUID tenantId, UUID subscriptionId, int after, int count) {
        for (int i = 1; i <= count; i++) {
            jdbc.update("""
                    INSERT INTO subscription_hospital_licenses (id, tenant_id, subscription_id, license_number, status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, 'AVAILABLE', now(), now())""", UUID.randomUUID(), tenantId, subscriptionId, after + i);
        }
    }

    // ------------------------------------------------------------------ renew / upgrade

    @Transactional
    public void renew(UUID id, RenewRequest r, LicensingActor actor) {
        Sub s = rows.require(id, true);
        if ("CANCELLED".equals(s.storedStatus())) throw LicensingErrors.conflict("SUBSCRIPTION_CANCELLED", "A cancelled subscription cannot be renewed. Assign a new one.");
        LocalDate today = today();
        boolean upgrade = r.planId() != null && !r.planId().equals(s.planId());
        PlanService.Plan plan = upgrade ? plans.plan(r.planId()) : null;
        if (plan != null && !plan.active()) throw LicensingErrors.invalid("PLAN_INACTIVE", "This plan is no longer offered.");
        String period = plan != null ? plan.billingPeriod() : s.billingPeriod();
        Integer customDays = plan != null ? plan.customPeriodDays() : s.customPeriodDays();
        LocalDate newEnds = r.endsOn();
        if (newEnds == null) {
            LocalDate start = SubscriptionLifecycle.renewalStart(s.endsOn(), today);
            int periods = r.periods() == null ? 1 : r.periods();
            if (periods < 1 || periods > 60) throw LicensingErrors.invalid("VALIDATION_FAILED", "Renew for 1-60 periods.");
            for (int i = 0; i < periods; i++) {
                newEnds = SubscriptionLifecycle.periodEnd(start, period, customDays);
                start = newEnds.plusDays(1);
            }
        }
        if (newEnds.isBefore(today) || (s.endsOn() != null && !newEnds.isAfter(s.endsOn()) && !upgrade)) {
            throw LicensingErrors.invalid("VALIDATION_FAILED", "The new end date must be after the current end date (" + s.endsOn() + ") and not in the past.");
        }
        UUID paymentId = r.payment() == null ? null : insertPayment(s, r.payment(), actor);
        int before = s.purchased();
        if (r.licenses() != null && r.licenses() != s.purchased()) applyQuantity(s, r.licenses(), "Renewal" + (upgrade ? " / upgrade" : ""), null, actor);
        String from = s.effectiveStatus(today);
        String newStored = "SUSPENDED".equals(s.storedStatus()) ? "SUSPENDED" : "ACTIVE";
        if (plan != null) {
            jdbc.update("""
                    UPDATE tenant_subscriptions SET plan_id = ?, plan_code = ?, plan_name = ?, billing_period = ?, custom_period_days = ?,
                        price_per_hospital = ?, base_price = ?, currency = ?, tax_percent = ?, after_expiry_policy = ?, grace_days = ?, legacy = FALSE
                    WHERE id = ?""", plan.id(), plan.planCode(), plan.planName(), plan.billingPeriod(), plan.customPeriodDays(),
                    plan.pricePerHospital(), plan.basePrice(), plan.currency(), plan.taxPercent(), plan.afterExpiryPolicy(), plan.graceDays(), id);
            setSubscriptionFeatures(id, s.tenantId(), plan.features(), actor);
        }
        jdbc.update("""
                UPDATE tenant_subscriptions SET ends_on = ?, status = ?, trial = FALSE, last_reminder_days = NULL, updated_at = now(), updated_by = ?,
                    version = version + 1 WHERE id = ?""", newEnds, newStored, actor.userId(), id);
        int after = rows.require(id, false).purchased();
        jdbc.update("""
                INSERT INTO subscription_renewals (id, tenant_id, subscription_id, renewal_type, previous_ends_on, new_ends_on, previous_plan_id, new_plan_id,
                    licenses_before, licenses_after, payment_id, note, renewed_by, renewed_by_name, renewed_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())""",
                UUID.randomUUID(), s.tenantId(), id, upgrade ? "UPGRADE" : "RENEWAL", s.endsOn(), newEnds, s.planId(), upgrade ? plan.id() : s.planId(),
                before, after, paymentId, LicensingRecorder.trim(r.note(), 500), actor.userId(), LicensingRecorder.trim(actor.name(), 200));
        String to = SubscriptionLifecycle.effectiveStatus(newStored, false, newEnds, s.graceDays(), today);
        recorder.status(s.tenantId(), "SUBSCRIPTION", id, from, to, upgrade ? "Upgraded" : "Renewed", actor);
        applySeatStatus(s.tenantId(), id, to, actor);
        recorder.transaction(s.tenantId(), id, upgrade ? "UPGRADED" : "RENEWED", before, after, null,
                r.payment() == null ? null : r.payment().paymentReference(),
                (upgrade ? "Upgraded to " + plan.planName() + ", " : "Renewed, ") + "now ends on " + newEnds
                        + (r.note() == null ? "" : ". " + r.note()), actor);
        recorder.changed(s.tenantId());
        notifier.notifyOrganisation(s.tenantId(), "renewed-" + id + "-" + newEnds, upgrade ? "Subscription upgraded" : "Subscription renewed",
                "Your subscription" + (upgrade ? " is now " + plan.planName() + " and" : "") + " runs until " + newEnds + "."
                        + ("SUSPENDED".equals(newStored) ? " It is still suspended; your service provider will reactivate it." : ""));
    }

    // ------------------------------------------------------------------ suspend / reactivate / cancel

    @Transactional
    public void suspend(UUID id, String reason, LicensingActor actor) {
        Sub s = rows.require(id, true);
        requireReason(reason);
        if ("SUSPENDED".equals(s.storedStatus()) || "CANCELLED".equals(s.storedStatus())) {
            throw LicensingErrors.conflict("INVALID_STATUS", "The subscription is already " + s.storedStatus().toLowerCase(Locale.ROOT) + ".");
        }
        setStatus(s, "SUSPENDED", reason, "SUSPENDED", actor);
        notifier.notifyOrganisation(s.tenantId(), "suspended-" + id + "-" + System.currentTimeMillis(), "Subscription suspended",
                "Your subscription was suspended: " + reason.trim() + ". Patient care continues; new hospitals and administrative changes are paused. Contact your service provider.");
    }

    @Transactional
    public void reactivate(UUID id, String reason, LicensingActor actor) {
        Sub s = rows.require(id, true);
        requireReason(reason);
        if (!"SUSPENDED".equals(s.storedStatus())) throw LicensingErrors.conflict("INVALID_STATUS", "Only a suspended subscription can be reactivated.");
        setStatus(s, s.trial() ? "TRIAL" : "ACTIVE", reason, "REACTIVATED", actor);
        notifier.notifyOrganisation(s.tenantId(), "reactivated-" + id + "-" + System.currentTimeMillis(), "Subscription reactivated",
                "Your subscription is active again until " + s.endsOn() + ".");
    }

    @Transactional
    public void cancel(UUID id, String reason, LicensingActor actor) {
        Sub s = rows.require(id, true);
        requireReason(reason);
        if ("CANCELLED".equals(s.storedStatus())) throw LicensingErrors.conflict("INVALID_STATUS", "The subscription is already cancelled.");
        int allocated = rows.allocated(id);
        if (allocated > 0) {
            throw LicensingErrors.conflict("LICENSES_IN_USE", allocated + " hospital" + (allocated == 1 ? " holds" : "s hold")
                    + " a licence of this subscription. Release them (close the hospitals first) or renew the subscription instead.");
        }
        jdbc.update("UPDATE subscription_hospital_licenses SET status = 'REVOKED', updated_at = now(), version = version + 1 WHERE subscription_id = ? AND status = 'AVAILABLE'", id);
        setStatus(s, "CANCELLED", reason, "CANCELLED", actor);
        notifier.notifyOrganisation(s.tenantId(), "cancelled-" + id, "Subscription cancelled", "Your subscription was cancelled: " + reason.trim() + ".");
    }

    private void setStatus(Sub s, String stored, String reason, String txType, LicensingActor actor) {
        LocalDate today = today();
        String from = s.effectiveStatus(today);
        jdbc.update("UPDATE tenant_subscriptions SET status = ?, status_reason = ?, updated_at = now(), updated_by = ?, version = version + 1 WHERE id = ?",
                stored, LicensingRecorder.trim(reason, 500), actor.userId(), s.id());
        String to = SubscriptionLifecycle.effectiveStatus(stored, s.trial(), s.endsOn(), s.graceDays(), today);
        recorder.status(s.tenantId(), "SUBSCRIPTION", s.id(), from, to, reason, actor);
        applySeatStatus(s.tenantId(), s.id(), to, actor);
        recorder.transaction(s.tenantId(), s.id(), txType, s.purchased(), s.purchased(), null, null, reason, actor);
        recorder.changed(s.tenantId());
    }

    /** Allocated licences follow the subscription: SUSPENDED or EXPIRED while it is, ALLOCATED again after renewal. */
    void applySeatStatus(UUID tenantId, UUID subscriptionId, String effective, LicensingActor actor) {
        String seat = switch (effective) {
            case "SUSPENDED" -> "SUSPENDED";
            case "EXPIRED" -> "EXPIRED";
            default -> "ALLOCATED";
        };
        List<Map<String, Object>> changed = jdbc.queryForList("""
                UPDATE subscription_hospital_licenses SET status = ?, updated_at = now(), version = version + 1
                WHERE subscription_id = ? AND hospital_id IS NOT NULL AND status <> ?
                RETURNING id, hospital_id""", seat, subscriptionId, seat);
        for (Map<String, Object> c : changed) {
            recorder.status(tenantId, "LICENSE", (UUID) c.get("id"), null, seat, "Subscription is " + effective.toLowerCase(Locale.ROOT), actor);
        }
    }

    // ------------------------------------------------------------------ terms, features, payments

    @Transactional
    public void updateTerms(UUID id, TermsRequest r, LicensingActor actor) {
        Sub s = rows.require(id, true);
        requireReason(r.reason());
        LocalDate ends = r.endsOn() == null ? s.endsOn() : r.endsOn();
        if (ends.isBefore(s.startsOn())) throw LicensingErrors.invalid("VALIDATION_FAILED", "The end date must be on or after the start date.");
        int grace = r.graceDays() == null ? s.graceDays() : r.graceDays();
        String policy = r.afterExpiryPolicy() == null ? s.policy() : r.afterExpiryPolicy();
        checkTerms(grace, policy, r.discountPercent(), r.taxPercent());
        LocalDate today = today();
        String from = s.effectiveStatus(today);
        jdbc.update("""
                UPDATE tenant_subscriptions SET ends_on = ?, grace_days = ?, after_expiry_policy = ?, price_per_hospital = ?, base_price = ?, currency = ?,
                    tax_percent = ?, discount_percent = ?, purchase_reference = ?, auto_renew = ?, notes = ?, updated_at = now(), updated_by = ?,
                    version = version + 1 WHERE id = ?""",
                ends, grace, policy, PlanService.money(r.pricePerHospital() == null ? s.pricePerHospital() : r.pricePerHospital()),
                PlanService.money(r.basePrice() == null ? s.basePrice() : r.basePrice()),
                PlanService.currency(r.currency() == null ? s.currency() : r.currency()),
                PlanService.money(r.taxPercent() == null ? s.taxPercent() : r.taxPercent()),
                PlanService.money(r.discountPercent() == null ? s.discountPercent() : r.discountPercent()),
                r.purchaseReference() == null ? s.purchaseReference() : LicensingRecorder.trim(r.purchaseReference(), 120),
                r.autoRenew() == null ? s.autoRenew() : r.autoRenew(), r.notes() == null ? s.notes() : LicensingRecorder.trim(r.notes(), 1000),
                actor.userId(), id);
        String to = SubscriptionLifecycle.effectiveStatus(s.storedStatus(), s.trial(), ends, grace, today);
        recorder.status(s.tenantId(), "SUBSCRIPTION", id, from, to, r.reason(), actor);
        applySeatStatus(s.tenantId(), id, to, actor);
        List<String> changes = new ArrayList<>();
        if (!ends.equals(s.endsOn())) changes.add("end date " + s.endsOn() + " -> " + ends);
        if (grace != s.graceDays()) changes.add("grace days " + s.graceDays() + " -> " + grace);
        if (!policy.equals(s.policy())) changes.add("after expiry " + s.policy() + " -> " + policy);
        recorder.transaction(s.tenantId(), id, "TERMS_CHANGED", s.purchased(), s.purchased(), null, r.purchaseReference(),
                (changes.isEmpty() ? "Prices or references updated" : String.join("; ", changes)) + ". Reason: " + r.reason().trim(), actor);
        recorder.changed(s.tenantId());
    }

    @Transactional
    public void setFeatures(UUID id, List<String> codes, String reason, LicensingActor actor) {
        Sub s = rows.require(id, true);
        requireReason(reason);
        List<String> before = rows.features(id);
        List<String> after = PlanService.list(plans.checkFeatures(codes));
        setSubscriptionFeatures(id, s.tenantId(), after, actor);
        recorder.transaction(s.tenantId(), id, "FEATURES_CHANGED", before.size(), after.size(), null, null,
                "Features: " + String.join(", ", after) + ". Reason: " + reason.trim(), actor);
        recorder.changed(s.tenantId());
    }

    private void setSubscriptionFeatures(UUID id, UUID tenantId, List<String> codes, LicensingActor actor) {
        jdbc.update("DELETE FROM organisation_subscription_features WHERE subscription_id = ?", id);
        for (String c : codes) {
            jdbc.update("""
                    INSERT INTO organisation_subscription_features (id, subscription_id, tenant_id, feature_code, created_at, created_by)
                    VALUES (?, ?, ?, ?, now(), ?)""", UUID.randomUUID(), id, tenantId, c, actor.userId());
        }
    }

    @Transactional
    public UUID recordPayment(UUID id, PaymentRequest p, LicensingActor actor) {
        Sub s = rows.require(id, true);
        UUID paymentId = insertPayment(s, p, actor);
        recorder.transaction(s.tenantId(), id, "PAYMENT_RECORDED", s.purchased(), s.purchased(), null, p.paymentReference(),
                p.amount() + " " + PlanService.currency(p.currency() == null ? s.currency() : p.currency()) + " paid on " + p.paidOn(), actor);
        return paymentId;
    }

    private UUID insertPayment(Sub s, PaymentRequest p, LicensingActor actor) {
        Map<String, String> errors = new LinkedHashMap<>();
        if (p.amount() == null || p.amount().signum() <= 0) errors.put("amount", "Enter the amount paid.");
        if (p.taxAmount() != null && p.taxAmount().signum() < 0) errors.put("taxAmount", "Cannot be negative.");
        if (p.paidOn() == null || p.paidOn().isAfter(today())) errors.put("paidOn", "Enter the payment date (not in the future).");
        if (p.paymentReference() == null || p.paymentReference().isBlank()) errors.put("paymentReference", "Enter the payment or transaction reference.");
        if (!errors.isEmpty()) throw LicensingErrors.invalid("VALIDATION_FAILED", "Check the payment details.").withErrors(errors);
        Integer dup = jdbc.queryForObject("SELECT count(*) FROM subscription_payments WHERE tenant_id = ? AND payment_reference = ?",
                Integer.class, s.tenantId(), p.paymentReference().trim());
        if (dup != null && dup > 0) throw LicensingErrors.conflict("PAYMENT_EXISTS", "A payment with reference " + p.paymentReference().trim() + " is already recorded.");
        UUID paymentId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO subscription_payments (id, tenant_id, subscription_id, amount, tax_amount, currency, paid_on, payment_method, payment_reference,
                    invoice_reference, note, recorded_by, recorded_by_name, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())""",
                paymentId, s.tenantId(), s.id(), PlanService.money(p.amount()), PlanService.money(p.taxAmount()),
                PlanService.currency(p.currency() == null ? s.currency() : p.currency()), p.paidOn(), LicensingRecorder.trim(p.paymentMethod(), 40),
                p.paymentReference().trim(), LicensingRecorder.trim(p.invoiceReference(), 120), LicensingRecorder.trim(p.note(), 500),
                actor.userId(), LicensingRecorder.trim(actor.name(), 200));
        return paymentId;
    }

    // ------------------------------------------------------------------ licence requests

    @Transactional
    public UUID request(UUID tenantId, String type, Integer licenses, UUID planId, String message, LicensingActor actor) {
        String t = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("ADDITIONAL_LICENSES", "RENEWAL", "UPGRADE").contains(t)) throw LicensingErrors.invalid("VALIDATION_FAILED", "Choose what you are asking for.");
        if ("ADDITIONAL_LICENSES".equals(t) && (licenses == null || licenses < 1 || licenses > 1000)) {
            throw LicensingErrors.invalid("VALIDATION_FAILED", "Enter how many more hospital licences you need (1-1000).");
        }
        if ("UPGRADE".equals(t) && planId != null) plans.plan(planId);
        Integer pending = jdbc.queryForObject("SELECT count(*) FROM license_requests WHERE tenant_id = ? AND request_type = ? AND status = 'PENDING'",
                Integer.class, tenantId, t);
        if (pending != null && pending > 0) throw LicensingErrors.conflict("REQUEST_PENDING", "You already have a pending request of this kind.");
        UUID sub = rows.current(tenantId, false).map(Sub::id).orElse(null);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO license_requests (id, tenant_id, subscription_id, request_type, requested_licenses, requested_plan_id, message, status,
                    requested_by, requested_by_name, requested_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, now())""",
                id, tenantId, sub, t, "ADDITIONAL_LICENSES".equals(t) ? licenses : null, "UPGRADE".equals(t) ? planId : null,
                LicensingRecorder.trim(message, 1000), actor.userId(), LicensingRecorder.trim(actor.name(), 200));
        recorder.transaction(tenantId, sub, "REQUEST_" + t, null, licenses, null, null, message, actor);
        notifier.notifyOrganisation(tenantId, "request-" + id, "Request sent to your service provider",
                "Your request (" + t.toLowerCase(Locale.ROOT).replace('_', ' ') + ") was sent. You will be told when it is decided.");
        return id;
    }

    /** Approves (for more licences, optionally applying them at once) or rejects a request. */
    @Transactional
    public void decide(UUID requestId, boolean approve, boolean apply, String note, LicensingActor actor) {
        List<Map<String, Object>> found = jdbc.queryForList("SELECT * FROM license_requests WHERE id = ? FOR UPDATE", requestId);
        if (found.isEmpty()) throw LicensingErrors.notFound("REQUEST_NOT_FOUND", "Request not found.");
        Map<String, Object> q = found.get(0);
        if (!"PENDING".equals(q.get("status"))) throw LicensingErrors.conflict("REQUEST_DECIDED", "This request was already decided.");
        if (!approve) requireReason(note);
        UUID tenantId = (UUID) q.get("tenant_id");
        if (approve && apply && "ADDITIONAL_LICENSES".equals(q.get("request_type"))) {
            Sub s = rows.current(tenantId, true).orElseThrow(() -> LicensingErrors.conflict("NO_SUBSCRIPTION", "The organisation has no subscription to add licences to."));
            applyQuantity(s, s.purchased() + (Integer) q.get("requested_licenses"), "Approved request: " + (note == null ? "" : note), null, actor);
        }
        jdbc.update("""
                UPDATE license_requests SET status = ?, decided_by = ?, decided_by_name = ?, decided_at = now(), decision_note = ?, version = version + 1
                WHERE id = ?""", approve ? "APPROVED" : "REJECTED", actor.userId(), LicensingRecorder.trim(actor.name(), 200),
                LicensingRecorder.trim(note, 1000), requestId);
        recorder.transaction(tenantId, (UUID) q.get("subscription_id"), approve ? "REQUEST_APPROVED" : "REQUEST_REJECTED", null, null, null, null, note, actor);
        notifier.notifyOrganisation(tenantId, "request-decided-" + requestId, approve ? "Request approved" : "Request declined",
                "Your " + String.valueOf(q.get("request_type")).toLowerCase(Locale.ROOT).replace('_', ' ') + " request was "
                        + (approve ? "approved" : "declined") + (note == null || note.isBlank() ? "." : ": " + note.trim()));
    }

    @Transactional
    public void cancelRequest(UUID tenantId, UUID requestId, LicensingActor actor) {
        int n = jdbc.update("""
                UPDATE license_requests SET status = 'CANCELLED', decided_by = ?, decided_by_name = ?, decided_at = now(), version = version + 1
                WHERE id = ? AND tenant_id = ? AND status = 'PENDING'""", actor.userId(), LicensingRecorder.trim(actor.name(), 200), requestId, tenantId);
        if (n == 0) throw LicensingErrors.notFound("REQUEST_NOT_FOUND", "No pending request found.");
    }

    // ------------------------------------------------------------------ settings

    @Transactional(readOnly = true)
    public Map<String, String> settings() {
        Map<String, String> out = new LinkedHashMap<>();
        jdbc.query("SELECT setting_key, setting_value FROM licensing_settings ORDER BY setting_key", rs -> { out.put(rs.getString(1), rs.getString(2)); });
        return out;
    }

    @Transactional
    public Map<String, String> updateSettings(Map<String, String> values, LicensingActor actor) {
        for (Map.Entry<String, String> e : values.entrySet()) {
            String v = e.getValue() == null ? "" : e.getValue().trim();
            switch (e.getKey()) {
                case "expiry_reminder_days" -> {
                    if (!v.matches("\\d{1,3}(\\s*,\\s*\\d{1,3})*")) {
                        throw LicensingErrors.invalid("VALIDATION_FAILED", "Reminder days: numbers separated by commas, for example 30,15,7,1.");
                    }
                    v = String.join(",", Arrays.stream(v.split(",")).map(String::trim).map(Integer::valueOf).distinct()
                            .sorted(java.util.Comparator.reverseOrder()).map(String::valueOf).toList());
                }
                case "legacy_term_months" -> {
                    if (!v.matches("\\d{1,2}") || Integer.parseInt(v) < 1) throw LicensingErrors.invalid("VALIDATION_FAILED", "Legacy term: 1-99 months.");
                }
                default -> throw LicensingErrors.invalid("UNKNOWN_SETTING", "Unknown setting " + e.getKey());
            }
            jdbc.update("UPDATE licensing_settings SET setting_value = ?, updated_at = now(), updated_by = ? WHERE setting_key = ?", v, actor.userId(), e.getKey());
        }
        return settings();
    }

    List<Integer> reminderDays() {
        String raw = settings().getOrDefault("expiry_reminder_days", "30,15,7,1");
        return Arrays.stream(raw.split(",")).map(String::trim).filter(x -> !x.isEmpty()).map(Integer::valueOf).toList();
    }

    // ------------------------------------------------------------------ daily job

    /** Writes date-driven status changes (grace, expiry) and sends expiry reminders. Safe to run often. */
    @Transactional
    public int syncStatuses(LocalDate today) {
        List<Sub> all = jdbc.query("SELECT " + SubscriptionRows.COLUMNS + " FROM tenant_subscriptions s WHERE s.licensing_managed AND s.status NOT IN ('CANCELLED') FOR UPDATE",
                SubscriptionRows::map);
        List<Integer> reminders = reminderDays();
        int changed = 0;
        for (Sub s : all) {
            String effective = s.effectiveStatus(today);
            if (!effective.equals(s.storedStatus()) && !"SUSPENDED".equals(s.storedStatus())) {
                jdbc.update("UPDATE tenant_subscriptions SET status = ?, updated_at = now(), version = version + 1 WHERE id = ?", effective, s.id());
                recorder.status(s.tenantId(), "SUBSCRIPTION", s.id(), s.storedStatus(), effective, "End date reached", LicensingActor.SYSTEM);
                applySeatStatus(s.tenantId(), s.id(), effective, LicensingActor.SYSTEM);
                recorder.transaction(s.tenantId(), s.id(), "GRACE_PERIOD".equals(effective) ? "GRACE_STARTED" : "EXPIRED",
                        s.purchased(), s.purchased(), null, null, "Subscription ended on " + s.endsOn(), LicensingActor.SYSTEM);
                recorder.changed(s.tenantId());
                if ("GRACE_PERIOD".equals(effective)) {
                    notifier.notifyOrganisation(s.tenantId(), "grace-" + s.id() + "-" + s.endsOn(), "Subscription ended: grace period",
                            "Your subscription ended on " + s.endsOn() + ". Everything keeps working until " + s.graceEndsOn()
                                    + ". Renew before then to avoid restrictions on administrative work.");
                } else if ("EXPIRED".equals(effective)) {
                    notifier.notifyOrganisation(s.tenantId(), "expired-" + s.id() + "-" + s.endsOn(), "Subscription expired",
                            "Your subscription has expired. Patient care and records stay available; new hospitals"
                                    + ("RESTRICT_ADMIN".equals(s.policy()) ? " and administrative changes" : "") + " are paused until it is renewed.");
                }
                changed++;
            }
            long left = SubscriptionLifecycle.daysLeft(s.endsOn(), today);
            if (("ACTIVE".equals(effective) || "TRIAL".equals(effective)) && left >= 1) {
                Integer due = reminders.stream().filter(d -> left <= d).min(Integer::compare).orElse(null);
                if (due != null && (s.lastReminderDays() == null || due < s.lastReminderDays())) {
                    jdbc.update("UPDATE tenant_subscriptions SET last_reminder_days = ? WHERE id = ?", due, s.id());
                    notifier.notifyOrganisation(s.tenantId(), "reminder-" + s.id() + "-" + s.endsOn() + "-" + due, "Subscription ends soon",
                            "Your " + s.planName() + " subscription ends on " + s.endsOn() + " (" + left + " day" + (left == 1 ? "" : "s")
                                    + " left). Ask your service provider to renew it.");
                    recorder.transaction(s.tenantId(), s.id(), "EXPIRY_REMINDER", null, null, null, null, left + " days left", LicensingActor.SYSTEM);
                }
            }
        }
        return changed;
    }

    private static void requireReason(String reason) {
        if (reason == null || reason.isBlank()) throw LicensingErrors.invalid("REASON_REQUIRED", "Enter a reason.");
    }

    private static void checkTerms(int grace, String policy, BigDecimal discount, BigDecimal tax) {
        if (grace < 0 || grace > 365) throw LicensingErrors.invalid("VALIDATION_FAILED", "Grace period must be 0-365 days.");
        if (!SubscriptionLifecycle.POLICIES.contains(policy)) throw LicensingErrors.invalid("VALIDATION_FAILED", "Choose WARN_ONLY or RESTRICT_ADMIN.");
        for (BigDecimal p : new BigDecimal[] {discount, tax}) {
            if (p != null && (p.signum() < 0 || p.compareTo(BigDecimal.valueOf(100)) > 0)) {
                throw LicensingErrors.invalid("VALIDATION_FAILED", "Percentages must be 0-100.");
            }
        }
    }
}
