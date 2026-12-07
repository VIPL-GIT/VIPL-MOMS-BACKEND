package com.tattvamedha.moms.tenant.licensing;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Subscription plans and the product feature catalogue (platform administrator). */
@Service
public class PlanService {

    private final JdbcTemplate jdbc;

    public PlanService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Feature(String code, String name, String description, String category) {
    }

    public record PlanRequest(String planCode, String planName, String description, String billingPeriod, Integer customPeriodDays,
                              Integer defaultHospitalLicenses, BigDecimal pricePerHospital, BigDecimal basePrice, String currency,
                              BigDecimal taxPercent, Integer trialDays, Integer graceDays, String afterExpiryPolicy, Boolean active,
                              List<String> features) {
    }

    public record Plan(UUID id, String planCode, String planName, String description, String billingPeriod, Integer customPeriodDays,
                       int defaultHospitalLicenses, BigDecimal pricePerHospital, BigDecimal basePrice, String currency,
                       BigDecimal taxPercent, int trialDays, int graceDays, String afterExpiryPolicy, boolean active,
                       List<String> features, int subscriptions) {
    }

    @Transactional(readOnly = true)
    public List<Feature> features() {
        return jdbc.query("SELECT code, name, description, category FROM licensing_features ORDER BY display_order, code",
                (rs, i) -> new Feature(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));
    }

    @Transactional(readOnly = true)
    public List<Plan> plans(boolean includeInactive) {
        return jdbc.query("""
                SELECT p.id, p.plan_code, p.plan_name, p.description, p.billing_period, p.custom_period_days, p.default_hospital_licenses,
                       p.price_per_hospital, p.base_price, p.currency, p.tax_percent, p.trial_days, p.grace_days, p.after_expiry_policy, p.active,
                       (SELECT count(*) FROM tenant_subscriptions s WHERE s.plan_id = p.id AND s.licensing_managed AND s.status <> 'CANCELLED')
                FROM subscription_plans p WHERE (? OR p.active) ORDER BY p.active DESC, p.plan_name""",
                (rs, i) -> new Plan(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        (Integer) rs.getObject(6), rs.getInt(7), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getString(10),
                        rs.getBigDecimal(11), rs.getInt(12), rs.getInt(13), rs.getString(14), rs.getBoolean(15),
                        planFeatures(rs.getObject(1, UUID.class)), rs.getInt(16)), includeInactive);
    }

    @Transactional(readOnly = true)
    public Plan plan(UUID id) {
        return plans(true).stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> LicensingErrors.notFound("PLAN_NOT_FOUND", "Subscription plan not found."));
    }

    List<String> planFeatures(UUID planId) {
        return jdbc.queryForList("SELECT feature_code FROM subscription_plan_features WHERE plan_id = ? ORDER BY feature_code", String.class, planId);
    }

    @Transactional
    public Plan create(PlanRequest r, LicensingActor actor) {
        validate(r, true);
        String code = r.planCode().trim().toUpperCase(Locale.ROOT);
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM subscription_plans WHERE plan_code = ?", Integer.class, code);
        if (exists != null && exists > 0) throw LicensingErrors.conflict("PLAN_CODE_EXISTS", "A plan with code " + code + " already exists.");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO subscription_plans (id, plan_code, plan_name, description, billing_period, custom_period_days, default_hospital_licenses,
                    price_per_hospital, base_price, currency, tax_percent, trial_days, grace_days, after_expiry_policy, active,
                    created_at, updated_at, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now(), ?)""",
                id, code, r.planName().trim(), blank(r.description()), period(r), customDays(r), nz(r.defaultHospitalLicenses(), 1),
                money(r.pricePerHospital()), money(r.basePrice()), currency(r.currency()), money(r.taxPercent()), nz(r.trialDays(), 0),
                nz(r.graceDays(), 15), policy(r.afterExpiryPolicy()), r.active() == null || r.active(), actor.userId());
        setFeatures(id, r.features(), actor);
        return plan(id);
    }

    @Transactional
    public Plan update(UUID id, PlanRequest r, LicensingActor actor) {
        plan(id);
        validate(r, false);
        jdbc.update("""
                UPDATE subscription_plans SET plan_name = ?, description = ?, billing_period = ?, custom_period_days = ?, default_hospital_licenses = ?,
                    price_per_hospital = ?, base_price = ?, currency = ?, tax_percent = ?, trial_days = ?, grace_days = ?, after_expiry_policy = ?,
                    active = ?, updated_at = now(), updated_by = ?, version = version + 1
                WHERE id = ?""",
                r.planName().trim(), blank(r.description()), period(r), customDays(r), nz(r.defaultHospitalLicenses(), 1),
                money(r.pricePerHospital()), money(r.basePrice()), currency(r.currency()), money(r.taxPercent()), nz(r.trialDays(), 0),
                nz(r.graceDays(), 15), policy(r.afterExpiryPolicy()), r.active() == null || r.active(), actor.userId(), id);
        if (r.features() != null) setFeatures(id, r.features(), actor);
        // Existing subscriptions keep their own terms and features: a plan change applies to new subscriptions and
        // upgrades only.
        return plan(id);
    }

    private void setFeatures(UUID planId, List<String> codes, LicensingActor actor) {
        Set<String> wanted = checkFeatures(codes);
        jdbc.update("DELETE FROM subscription_plan_features WHERE plan_id = ?", planId);
        for (String c : wanted) {
            jdbc.update("INSERT INTO subscription_plan_features (id, plan_id, feature_code, created_at, created_by) VALUES (?, ?, ?, now(), ?)",
                    UUID.randomUUID(), planId, c, actor.userId());
        }
    }

    Set<String> checkFeatures(List<String> codes) {
        Set<String> known = new LinkedHashSet<>(jdbc.queryForList("SELECT code FROM licensing_features", String.class));
        Set<String> wanted = new LinkedHashSet<>();
        for (String c : codes == null ? List.<String>of() : codes) {
            String code = c == null ? "" : c.trim().toUpperCase(Locale.ROOT);
            if (!known.contains(code)) throw LicensingErrors.invalid("UNKNOWN_FEATURE", "Unknown feature: " + c);
            wanted.add(code);
        }
        return wanted;
    }

    private static void validate(PlanRequest r, boolean creating) {
        Map<String, String> errors = new java.util.LinkedHashMap<>();
        if (creating && (r.planCode() == null || !r.planCode().trim().matches("[A-Za-z0-9_-]{2,60}"))) {
            errors.put("planCode", "Use 2-60 letters, digits, - or _.");
        }
        if (r.planName() == null || r.planName().isBlank() || r.planName().trim().length() > 150) errors.put("planName", "Enter a plan name (up to 150 characters).");
        String p = r.billingPeriod() == null ? "" : r.billingPeriod().trim().toUpperCase(Locale.ROOT);
        if (!SubscriptionLifecycle.PERIODS.contains(p)) errors.put("billingPeriod", "Choose monthly, quarterly, half-yearly, annual or custom.");
        if ("CUSTOM".equals(p) && (r.customPeriodDays() == null || r.customPeriodDays() < 1 || r.customPeriodDays() > 3660)) {
            errors.put("customPeriodDays", "Enter the number of days (1-3660).");
        }
        if (r.defaultHospitalLicenses() != null && (r.defaultHospitalLicenses() < 0 || r.defaultHospitalLicenses() > 10000)) {
            errors.put("defaultHospitalLicenses", "Use 0-10000.");
        }
        negative(errors, "pricePerHospital", r.pricePerHospital());
        negative(errors, "basePrice", r.basePrice());
        if (r.taxPercent() != null && (r.taxPercent().signum() < 0 || r.taxPercent().compareTo(BigDecimal.valueOf(100)) > 0)) {
            errors.put("taxPercent", "Use 0-100.");
        }
        if (r.trialDays() != null && (r.trialDays() < 0 || r.trialDays() > 365)) errors.put("trialDays", "Use 0-365.");
        if (r.graceDays() != null && (r.graceDays() < 0 || r.graceDays() > 365)) errors.put("graceDays", "Use 0-365.");
        if (r.afterExpiryPolicy() != null && !SubscriptionLifecycle.POLICIES.contains(r.afterExpiryPolicy())) {
            errors.put("afterExpiryPolicy", "Choose WARN_ONLY or RESTRICT_ADMIN.");
        }
        if (r.currency() != null && !r.currency().trim().matches("[A-Za-z]{3}")) errors.put("currency", "Use a 3-letter currency code.");
        if (!errors.isEmpty()) {
            throw LicensingErrors.invalid("VALIDATION_FAILED", "Check the plan details.").withErrors(errors);
        }
    }

    private static void negative(Map<String, String> errors, String field, BigDecimal v) {
        if (v != null && v.signum() < 0) errors.put(field, "Cannot be negative.");
    }

    private static String period(PlanRequest r) {
        return r.billingPeriod().trim().toUpperCase(Locale.ROOT);
    }

    private static Integer customDays(PlanRequest r) {
        return "CUSTOM".equals(period(r)) ? r.customPeriodDays() : null;
    }

    static BigDecimal money(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    static String currency(String c) {
        return c == null || c.isBlank() ? "INR" : c.trim().toUpperCase(Locale.ROOT);
    }

    private static String policy(String p) {
        return p == null || p.isBlank() ? "RESTRICT_ADMIN" : p;
    }

    private static int nz(Integer v, int d) {
        return v == null ? d : v;
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static List<String> list(Set<String> s) {
        return new ArrayList<>(s);
    }
}
