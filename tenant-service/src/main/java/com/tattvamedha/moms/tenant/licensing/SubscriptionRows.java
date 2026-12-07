package com.tattvamedha.moms.tenant.licensing;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Reads licensing subscriptions (tenant_subscriptions rows with licensing_managed = true). */
@Component
public class SubscriptionRows {

    public record Sub(UUID id, UUID tenantId, UUID planId, String planCode, String planName, String storedStatus, LocalDate startsOn,
                      LocalDate endsOn, boolean trial, int graceDays, String policy, int purchased, String billingPeriod,
                      Integer customPeriodDays, BigDecimal pricePerHospital, BigDecimal basePrice, String currency,
                      BigDecimal taxPercent, BigDecimal discountPercent, String purchaseReference, boolean autoRenew, String notes,
                      boolean legacy, String statusReason, Integer lastReminderDays) {

        public String effectiveStatus(LocalDate today) {
            return SubscriptionLifecycle.effectiveStatus(storedStatus, trial, endsOn, graceDays, today);
        }

        public LocalDate graceEndsOn() {
            return endsOn == null ? null : endsOn.plusDays(graceDays);
        }
    }

    static final String COLUMNS = """
            s.id, s.tenant_id, s.plan_id, s.plan_code, s.plan_name, s.status, s.starts_on, s.ends_on, s.trial, s.grace_days,
            s.after_expiry_policy, s.purchased_licenses, s.billing_period, s.custom_period_days, s.price_per_hospital, s.base_price,
            s.currency, s.tax_percent, s.discount_percent, s.purchase_reference, s.auto_renew, s.notes, s.legacy, s.status_reason,
            s.last_reminder_days""";

    private final JdbcTemplate jdbc;

    public SubscriptionRows(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    static Sub map(ResultSet rs, int i) throws SQLException {
        return new Sub(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4),
                rs.getString(5), rs.getString(6), rs.getObject(7, LocalDate.class), rs.getObject(8, LocalDate.class), rs.getBoolean(9),
                rs.getInt(10), rs.getString(11), rs.getInt(12), rs.getString(13), (Integer) rs.getObject(14), rs.getBigDecimal(15),
                rs.getBigDecimal(16), rs.getString(17), rs.getBigDecimal(18), rs.getBigDecimal(19), rs.getString(20), rs.getBoolean(21),
                rs.getString(22), rs.getBoolean(23), rs.getString(24), (Integer) rs.getObject(25));
    }

    public Optional<Sub> byId(UUID id, boolean lock) {
        List<Sub> rows = jdbc.query("SELECT " + COLUMNS + " FROM tenant_subscriptions s WHERE s.id = ? AND s.licensing_managed"
                + (lock ? " FOR UPDATE" : ""), SubscriptionRows::map, id);
        return rows.stream().findFirst();
    }

    /** The organisation's current (not cancelled) licensing subscription. */
    public Optional<Sub> current(UUID tenantId, boolean lock) {
        List<Sub> rows = jdbc.query("SELECT " + COLUMNS + " FROM tenant_subscriptions s WHERE s.tenant_id = ? AND s.licensing_managed"
                + " AND s.status <> 'CANCELLED'" + (lock ? " FOR UPDATE" : ""), SubscriptionRows::map, tenantId);
        return rows.stream().findFirst();
    }

    public Sub require(UUID id, boolean lock) {
        return byId(id, lock).orElseThrow(() -> LicensingErrors.notFound("SUBSCRIPTION_NOT_FOUND", "Subscription not found."));
    }

    public int allocated(UUID subscriptionId) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM subscription_hospital_licenses WHERE subscription_id = ? AND hospital_id IS NOT NULL""",
                Integer.class, subscriptionId);
        return n == null ? 0 : n;
    }

    public List<String> features(UUID subscriptionId) {
        return jdbc.queryForList("SELECT feature_code FROM organisation_subscription_features WHERE subscription_id = ? ORDER BY feature_code",
                String.class, subscriptionId);
    }

    public String tenantName(UUID tenantId) {
        List<String> n = jdbc.queryForList("SELECT tenant_name FROM tenants WHERE id = ?", String.class, tenantId);
        return n.isEmpty() ? "Organisation" : n.get(0);
    }
}
