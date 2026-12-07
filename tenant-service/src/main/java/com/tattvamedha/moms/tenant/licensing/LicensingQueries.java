package com.tattvamedha.moms.tenant.licensing;

import com.tattvamedha.moms.tenant.licensing.SubscriptionRows.Sub;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Read models for the licensing pages, reports and the entitlement answer. */
@Service
public class LicensingQueries {

    /** The effective status in SQL (same rule as {@link SubscriptionLifecycle#effectiveStatus}), in India time. */
    static final String EFFECTIVE = """
            (CASE WHEN s.status IN ('SUSPENDED', 'CANCELLED') THEN s.status
                  WHEN (now() AT TIME ZONE 'Asia/Kolkata')::date <= s.ends_on THEN (CASE WHEN s.trial THEN 'TRIAL' ELSE 'ACTIVE' END)
                  WHEN (now() AT TIME ZONE 'Asia/Kolkata')::date <= s.ends_on + s.grace_days THEN 'GRACE_PERIOD'
                  ELSE 'EXPIRED' END)""";

    private final JdbcTemplate jdbc;
    private final SubscriptionRows rows;

    public LicensingQueries(JdbcTemplate jdbc, SubscriptionRows rows) {
        this.jdbc = jdbc;
        this.rows = rows;
    }

    // ------------------------------------------------------------------ list and detail

    public record SubscriptionSummary(UUID id, UUID tenantId, String organisation, String tenantCode, String planName, String status,
                                      LocalDate startsOn, LocalDate endsOn, long daysLeft, int purchased, int allocated, int available,
                                      boolean legacy, String currency, BigDecimal periodTotal) {
    }

    public record Page<T>(List<T> content, int page, int size, long total) {
    }

    @Transactional(readOnly = true)
    public Page<SubscriptionSummary> subscriptions(String search, String status, UUID planId, Integer expiringWithinDays, String sort,
                                                   int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), 200);
        int safePage = Math.max(page, 0);
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE s.licensing_managed");
        if (search != null && !search.isBlank()) {
            where.append(" AND (lower(t.tenant_name) LIKE ? OR lower(t.tenant_code) LIKE ?)");
            String term = "%" + search.trim().toLowerCase(Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(term);
            args.add(term);
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND ").append(EFFECTIVE).append(" = ?");
            args.add(status.trim().toUpperCase(Locale.ROOT));
        } else {
            where.append(" AND s.status <> 'CANCELLED'");
        }
        if (planId != null) {
            where.append(" AND s.plan_id = ?");
            args.add(planId);
        }
        if (expiringWithinDays != null) {
            where.append(" AND s.ends_on <= (now() AT TIME ZONE 'Asia/Kolkata')::date + ? AND s.status NOT IN ('CANCELLED')");
            args.add(expiringWithinDays);
        }
        String order = switch (sort == null ? "" : sort) {
            case "endsOn" -> "s.ends_on, t.tenant_name";
            case "-endsOn" -> "s.ends_on DESC, t.tenant_name";
            case "licenses" -> "s.purchased_licenses DESC, t.tenant_name";
            case "utilisation" -> "allocated::numeric / greatest(s.purchased_licenses, 1) DESC, t.tenant_name";
            default -> "t.tenant_name, s.starts_on DESC";
        };
        Long total = jdbc.queryForObject("SELECT count(*) FROM tenant_subscriptions s JOIN tenants t ON t.id = s.tenant_id" + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(safeSize);
        pageArgs.add(safePage * safeSize);
        List<SubscriptionSummary> content = jdbc.query("""
                SELECT * FROM (SELECT s.id, s.tenant_id, t.tenant_name, t.tenant_code, s.plan_name, """ + EFFECTIVE + """
                        AS effective, s.starts_on, s.ends_on, s.purchased_licenses,
                       (SELECT count(*) FROM subscription_hospital_licenses l WHERE l.subscription_id = s.id AND l.hospital_id IS NOT NULL) AS allocated,
                       s.legacy, s.currency, s.price_per_hospital, s.base_price, s.discount_percent, s.tax_percent
                FROM tenant_subscriptions s JOIN tenants t ON t.id = s.tenant_id""" + where + ") s ORDER BY " + order.replace("t.tenant_name", "s.tenant_name")
                + " LIMIT ? OFFSET ?", (rs, i) -> summary(rs), pageArgs.toArray());
        return new Page<>(content, safePage, safeSize, total == null ? 0 : total);
    }

    private static SubscriptionSummary summary(ResultSet rs) throws SQLException {
        int purchased = rs.getInt("purchased_licenses");
        int allocated = rs.getInt("allocated");
        LocalDate ends = rs.getObject("ends_on", LocalDate.class);
        return new SubscriptionSummary(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getString("tenant_name"),
                rs.getString("tenant_code"), rs.getString("plan_name"), rs.getString("effective"), rs.getObject("starts_on", LocalDate.class), ends,
                SubscriptionLifecycle.daysLeft(ends, SubscriptionService.today()), purchased, allocated, Math.max(purchased - allocated, 0),
                rs.getBoolean("legacy"), rs.getString("currency"),
                SubscriptionLifecycle.price(purchased, rs.getBigDecimal("price_per_hospital"), rs.getBigDecimal("base_price"),
                        rs.getBigDecimal("discount_percent"), rs.getBigDecimal("tax_percent")).total());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detail(UUID id) {
        Sub s = rows.require(id, false);
        return detailOf(s, true);
    }

    private Map<String, Object> detailOf(Sub s, boolean platform) {
        LocalDate today = SubscriptionService.today();
        int allocated = rows.allocated(s.id());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", s.id());
        m.put("tenantId", s.tenantId());
        m.put("organisation", rows.tenantName(s.tenantId()));
        m.put("planId", s.planId());
        m.put("planCode", s.planCode());
        m.put("planName", s.planName());
        m.put("status", s.effectiveStatus(today));
        m.put("statusReason", s.statusReason());
        m.put("trial", s.trial());
        m.put("legacy", s.legacy());
        m.put("startsOn", s.startsOn());
        m.put("endsOn", s.endsOn());
        m.put("graceDays", s.graceDays());
        m.put("graceEndsOn", s.graceEndsOn());
        m.put("daysLeft", SubscriptionLifecycle.daysLeft(s.endsOn(), today));
        m.put("afterExpiryPolicy", s.policy());
        m.put("billingPeriod", s.billingPeriod());
        m.put("customPeriodDays", s.customPeriodDays());
        m.put("purchasedLicenses", s.purchased());
        m.put("allocatedLicenses", allocated);
        m.put("availableLicenses", Math.max(s.purchased() - allocated, 0));
        m.put("features", rows.features(s.id()));
        m.put("hospitals", licensedHospitals(s.id()));
        m.put("renewals", renewals(s.id()));
        m.put("payments", payments(s.tenantId(), null, null));
        m.put("requests", requests(s.tenantId(), null));
        if (platform) {
            m.put("pricePerHospital", s.pricePerHospital());
            m.put("basePrice", s.basePrice());
            m.put("currency", s.currency());
            m.put("taxPercent", s.taxPercent());
            m.put("discountPercent", s.discountPercent());
            m.put("price", SubscriptionLifecycle.price(s.purchased(), s.pricePerHospital(), s.basePrice(), s.discountPercent(), s.taxPercent()));
            m.put("purchaseReference", s.purchaseReference());
            m.put("autoRenew", s.autoRenew());
            m.put("notes", s.notes());
            m.put("licenses", licenses(s.id()));
            m.put("allocations", allocations(s.id()));
            m.put("transactions", transactions(s.tenantId(), 200));
            m.put("statusHistory", statusHistory(s.id()));
        } else {
            // Organisation administrators see what they bought and paid, not the platform's internal notes.
            m.put("currency", s.currency());
            m.put("price", SubscriptionLifecycle.price(s.purchased(), s.pricePerHospital(), s.basePrice(), s.discountPercent(), s.taxPercent()));
            m.put("allocations", allocations(s.id()));
        }
        return m;
    }

    private List<Map<String, Object>> licensedHospitals(UUID subscriptionId) {
        return jdbc.query("""
                SELECT a.hospital_id, a.hospital_name, l.license_number, l.status, a.allocated_at, a.allocated_by_name
                FROM hospital_license_allocations a JOIN subscription_hospital_licenses l ON l.id = a.license_id
                WHERE a.subscription_id = ? AND a.released_at IS NULL ORDER BY l.license_number""",
                (rs, i) -> map("hospitalId", rs.getObject(1, UUID.class), "hospitalName", rs.getString(2), "licenseNumber", rs.getInt(3),
                        "licenseStatus", rs.getString(4), "allocatedAt", ts(rs, 5), "allocatedBy", rs.getString(6)), subscriptionId);
    }

    private List<Map<String, Object>> licenses(UUID subscriptionId) {
        return jdbc.query("""
                SELECT l.id, l.license_number, l.status, l.hospital_id, a.hospital_name, l.allocated_at FROM subscription_hospital_licenses l
                LEFT JOIN hospital_license_allocations a ON a.license_id = l.id AND a.released_at IS NULL
                WHERE l.subscription_id = ? ORDER BY l.license_number""",
                (rs, i) -> map("licenseId", rs.getObject(1, UUID.class), "licenseNumber", rs.getInt(2), "status", rs.getString(3),
                        "hospitalId", rs.getObject(4, UUID.class), "hospitalName", rs.getString(5), "allocatedAt", ts(rs, 6)), subscriptionId);
    }

    private List<Map<String, Object>> allocations(UUID subscriptionId) {
        return jdbc.query("""
                SELECT a.id, a.hospital_id, a.hospital_name, l.license_number, a.allocated_at, a.allocated_by_name, a.released_at, a.released_by_name,
                       a.release_reason FROM hospital_license_allocations a JOIN subscription_hospital_licenses l ON l.id = a.license_id
                WHERE a.subscription_id = ? ORDER BY a.allocated_at DESC LIMIT 500""",
                (rs, i) -> map("allocationId", rs.getObject(1, UUID.class), "hospitalId", rs.getObject(2, UUID.class), "hospitalName", rs.getString(3),
                        "licenseNumber", rs.getInt(4), "allocatedAt", ts(rs, 5), "allocatedBy", rs.getString(6), "releasedAt", ts(rs, 7),
                        "releasedBy", rs.getString(8), "releaseReason", rs.getString(9)), subscriptionId);
    }

    private List<Map<String, Object>> renewals(UUID subscriptionId) {
        return jdbc.query("""
                SELECT r.renewal_type, r.previous_ends_on, r.new_ends_on, pp.plan_name, np.plan_name, r.licenses_before, r.licenses_after,
                       r.note, r.renewed_by_name, r.renewed_at, p.payment_reference
                FROM subscription_renewals r LEFT JOIN subscription_plans pp ON pp.id = r.previous_plan_id
                LEFT JOIN subscription_plans np ON np.id = r.new_plan_id LEFT JOIN subscription_payments p ON p.id = r.payment_id
                WHERE r.subscription_id = ? ORDER BY r.renewed_at DESC""",
                (rs, i) -> map("type", rs.getString(1), "previousEndsOn", rs.getObject(2, LocalDate.class), "newEndsOn", rs.getObject(3, LocalDate.class),
                        "previousPlan", rs.getString(4), "newPlan", rs.getString(5), "licensesBefore", rs.getObject(6), "licensesAfter", rs.getObject(7),
                        "note", rs.getString(8), "renewedBy", rs.getString(9), "renewedAt", ts(rs, 10), "paymentReference", rs.getString(11)),
                subscriptionId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> payments(UUID tenantId, LocalDate from, LocalDate to) {
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (tenantId != null) {
            where.append(" AND p.tenant_id = ?");
            args.add(tenantId);
        }
        if (from != null) {
            where.append(" AND p.paid_on >= ?");
            args.add(from);
        }
        if (to != null) {
            where.append(" AND p.paid_on <= ?");
            args.add(to);
        }
        return jdbc.query("""
                SELECT p.id, p.tenant_id, t.tenant_name, p.amount, p.tax_amount, p.currency, p.paid_on, p.payment_method, p.payment_reference,
                       p.invoice_reference, p.note, p.recorded_by_name FROM subscription_payments p JOIN tenants t ON t.id = p.tenant_id"""
                        + where + " ORDER BY p.paid_on DESC, p.created_at DESC LIMIT 1000",
                (rs, i) -> map("paymentId", rs.getObject(1, UUID.class), "tenantId", rs.getObject(2, UUID.class), "organisation", rs.getString(3),
                        "amount", rs.getBigDecimal(4), "taxAmount", rs.getBigDecimal(5), "currency", rs.getString(6), "paidOn", rs.getObject(7, LocalDate.class),
                        "method", rs.getString(8), "paymentReference", rs.getString(9), "invoiceReference", rs.getString(10), "note", rs.getString(11),
                        "recordedBy", rs.getString(12)), args.toArray());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> requests(UUID tenantId, String status) {
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (tenantId != null) {
            where.append(" AND r.tenant_id = ?");
            args.add(tenantId);
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND r.status = ?");
            args.add(status.trim().toUpperCase(Locale.ROOT));
        }
        return jdbc.query("""
                SELECT r.id, r.tenant_id, t.tenant_name, r.request_type, r.requested_licenses, p.plan_name, r.message, r.status, r.requested_by_name,
                       r.requested_at, r.decided_by_name, r.decided_at, r.decision_note
                FROM license_requests r JOIN tenants t ON t.id = r.tenant_id LEFT JOIN subscription_plans p ON p.id = r.requested_plan_id"""
                        + where + " ORDER BY (r.status = 'PENDING') DESC, r.requested_at DESC LIMIT 500",
                (rs, i) -> map("requestId", rs.getObject(1, UUID.class), "tenantId", rs.getObject(2, UUID.class), "organisation", rs.getString(3),
                        "type", rs.getString(4), "requestedLicenses", rs.getObject(5), "requestedPlan", rs.getString(6), "message", rs.getString(7),
                        "status", rs.getString(8), "requestedBy", rs.getString(9), "requestedAt", ts(rs, 10), "decidedBy", rs.getString(11),
                        "decidedAt", ts(rs, 12), "decisionNote", rs.getString(13)), args.toArray());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> transactions(UUID tenantId, int limit) {
        return jdbc.query("""
                SELECT transaction_type, quantity_before, quantity_after, hospital_id, reference, note, actor_name, created_at
                FROM license_transactions WHERE tenant_id = ? ORDER BY created_at DESC LIMIT ?""",
                (rs, i) -> map("type", rs.getString(1), "before", rs.getObject(2), "after", rs.getObject(3), "hospitalId", rs.getObject(4, UUID.class),
                        "reference", rs.getString(5), "note", rs.getString(6), "by", rs.getString(7), "at", ts(rs, 8)), tenantId, limit);
    }

    private List<Map<String, Object>> statusHistory(UUID subscriptionId) {
        return jdbc.query("""
                SELECT from_status, to_status, reason, actor_name, changed_at FROM license_status_history
                WHERE entity_id = ? ORDER BY changed_at DESC LIMIT 200""",
                (rs, i) -> map("from", rs.getString(1), "to", rs.getString(2), "reason", rs.getString(3), "by", rs.getString(4), "at", ts(rs, 5)),
                subscriptionId);
    }

    // ------------------------------------------------------------------ dashboard and reports

    @Transactional(readOnly = true)
    public Map<String, Object> dashboard(LocalDate from, LocalDate to) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("organisations", jdbc.queryForObject("SELECT count(*) FROM tenants WHERE NOT deleted", Long.class));
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (String st : List.of("TRIAL", "ACTIVE", "GRACE_PERIOD", "EXPIRED", "SUSPENDED")) byStatus.put(st, 0L);
        jdbc.query("SELECT " + EFFECTIVE + ", count(*) FROM tenant_subscriptions s WHERE s.licensing_managed AND s.status <> 'CANCELLED' GROUP BY 1",
                rs -> { byStatus.put(rs.getString(1), rs.getLong(2)); });
        m.put("subscriptionsByStatus", byStatus);
        m.put("organisationsWithoutSubscription", jdbc.queryForObject("""
                SELECT count(*) FROM tenants t WHERE NOT t.deleted AND NOT EXISTS (SELECT 1 FROM tenant_subscriptions s
                    WHERE s.tenant_id = t.id AND s.licensing_managed AND s.status <> 'CANCELLED')""", Long.class));
        Map<String, Object> totals = jdbc.queryForMap("""
                SELECT coalesce(sum(s.purchased_licenses), 0) AS purchased,
                       (SELECT count(*) FROM subscription_hospital_licenses l JOIN tenant_subscriptions x ON x.id = l.subscription_id
                        WHERE l.hospital_id IS NOT NULL AND x.status <> 'CANCELLED') AS allocated
                FROM tenant_subscriptions s WHERE s.licensing_managed AND s.status <> 'CANCELLED'""");
        long purchased = ((Number) totals.get("purchased")).longValue();
        long allocated = ((Number) totals.get("allocated")).longValue();
        m.put("purchasedLicenses", purchased);
        m.put("allocatedLicenses", allocated);
        m.put("availableLicenses", Math.max(purchased - allocated, 0));
        m.put("upcomingRenewals", subscriptions(null, null, null, 30, "endsOn", 0, 20).content());
        m.put("pendingRequests", jdbc.queryForObject("SELECT count(*) FROM license_requests WHERE status = 'PENDING'", Long.class));
        m.put("pendingAdditionalLicenseRequests",
                jdbc.queryForObject("SELECT count(*) FROM license_requests WHERE status = 'PENDING' AND request_type = 'ADDITIONAL_LICENSES'", Long.class));
        m.put("pendingRenewalRequests",
                jdbc.queryForObject("SELECT count(*) FROM license_requests WHERE status = 'PENDING' AND request_type IN ('RENEWAL', 'UPGRADE')", Long.class));
        LocalDate f = from == null ? SubscriptionService.today().withDayOfYear(1) : from;
        LocalDate t = to == null ? SubscriptionService.today() : to;
        List<Map<String, Object>> revenue = jdbc.query("""
                SELECT currency, sum(amount), sum(tax_amount), count(*) FROM subscription_payments WHERE paid_on BETWEEN ? AND ? GROUP BY currency ORDER BY 1""",
                (rs, i) -> map("currency", rs.getString(1), "amount", rs.getBigDecimal(2), "tax", rs.getBigDecimal(3), "payments", rs.getLong(4)), f, t);
        m.put("revenue", map("from", f, "to", t, "byCurrency", revenue));
        m.put("utilisation", subscriptions(null, null, null, null, "utilisation", 0, 10).content());
        return m;
    }

    /** Organisation-wise licence utilisation as CSV (all current subscriptions). */
    @Transactional(readOnly = true)
    public String utilisationCsv(String status) {
        StringBuilder csv = new StringBuilder("Organisation,Code,Plan,Status,Starts on,Ends on,Days left,Purchased,Allocated,Available,Utilisation %,Legacy,Currency,Period total\n");
        int page = 0;
        while (true) {
            Page<SubscriptionSummary> p = subscriptions(null, status, null, null, null, page, 200);
            for (SubscriptionSummary s : p.content()) {
                csv.append(cell(s.organisation())).append(',').append(cell(s.tenantCode())).append(',').append(cell(s.planName())).append(',')
                        .append(s.status()).append(',').append(s.startsOn()).append(',').append(s.endsOn()).append(',').append(s.daysLeft()).append(',')
                        .append(s.purchased()).append(',').append(s.allocated()).append(',').append(s.available()).append(',')
                        .append(s.purchased() == 0 ? 0 : Math.round(s.allocated() * 100.0 / s.purchased())).append(',').append(s.legacy()).append(',')
                        .append(s.currency()).append(',').append(s.periodTotal()).append('\n');
            }
            if ((long) (page + 1) * 200 >= p.total()) break;
            page++;
        }
        return csv.toString();
    }

    @Transactional(readOnly = true)
    public String paymentsCsv(LocalDate from, LocalDate to) {
        StringBuilder csv = new StringBuilder("Paid on,Organisation,Amount,Tax,Currency,Method,Payment reference,Invoice reference,Recorded by\n");
        for (Map<String, Object> p : payments(null, from, to)) {
            csv.append(p.get("paidOn")).append(',').append(cell((String) p.get("organisation"))).append(',').append(p.get("amount")).append(',')
                    .append(p.get("taxAmount")).append(',').append(p.get("currency")).append(',').append(cell((String) p.get("method"))).append(',')
                    .append(cell((String) p.get("paymentReference"))).append(',').append(cell((String) p.get("invoiceReference"))).append(',')
                    .append(cell((String) p.get("recordedBy"))).append('\n');
        }
        return csv.toString();
    }

    /** CSV cell; a leading = + - @ is neutralised so spreadsheets do not run it as a formula. */
    static String cell(String v) {
        if (v == null) return "";
        String s = v;
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    // ------------------------------------------------------------------ organisation view

    @Transactional(readOnly = true)
    public Map<String, Object> organisation(UUID tenantId) {
        Optional<Sub> s = rows.current(tenantId, false);
        if (s.isEmpty()) {
            Map<String, Object> none = new LinkedHashMap<>();
            none.put("subscribed", false);
            none.put("organisation", rows.tenantName(tenantId));
            none.put("requests", requests(tenantId, null));
            none.put("message", "Your organisation has no hospital licence subscription yet. New hospitals cannot be created until your service provider assigns one.");
            return none;
        }
        Map<String, Object> m = detailOf(s.get(), false);
        m.put("subscribed", true);
        m.put("warnings", warnings(s.get()));
        return m;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> banner(UUID tenantId) {
        Optional<Sub> s = rows.current(tenantId, false);
        if (s.isEmpty()) return map("subscribed", false);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("subscribed", true);
        LocalDate today = SubscriptionService.today();
        m.put("status", s.get().effectiveStatus(today));
        m.put("endsOn", s.get().endsOn());
        m.put("graceEndsOn", s.get().graceEndsOn());
        m.put("daysLeft", SubscriptionLifecycle.daysLeft(s.get().endsOn(), today));
        m.put("afterExpiryPolicy", s.get().policy());
        m.put("warnings", warnings(s.get()));
        return m;
    }

    private List<String> warnings(Sub s) {
        LocalDate today = SubscriptionService.today();
        List<String> w = new ArrayList<>();
        String status = s.effectiveStatus(today);
        long left = SubscriptionLifecycle.daysLeft(s.endsOn(), today);
        int allocated = rows.allocated(s.id());
        switch (status) {
            case "GRACE_PERIOD" -> w.add("Your subscription ended on " + s.endsOn() + ". Renew before " + s.graceEndsOn() + " to avoid restrictions.");
            case "EXPIRED" -> w.add("Your subscription has expired. Patient care continues, but new hospitals"
                    + ("RESTRICT_ADMIN".equals(s.policy()) ? " and administrative changes" : "") + " are paused until it is renewed.");
            case "SUSPENDED" -> w.add("Your subscription is suspended. Patient care continues. Contact your service provider.");
            default -> {
                List<Integer> days = reminderDays();
                int first = days.isEmpty() ? 30 : days.get(0);
                if (left <= first) w.add("Your subscription ends on " + s.endsOn() + " (" + left + " day" + (left == 1 ? "" : "s") + " left).");
            }
        }
        if (allocated >= s.purchased()) w.add(SubscriptionLifecycle.exhaustedMessage(s.purchased()));
        return w;
    }

    private List<Integer> reminderDays() {
        List<String> v = jdbc.queryForList("SELECT setting_value FROM licensing_settings WHERE setting_key = 'expiry_reminder_days'", String.class);
        if (v.isEmpty()) return List.of(30);
        return java.util.Arrays.stream(v.get(0).split(",")).map(String::trim).filter(x -> !x.isEmpty()).map(Integer::valueOf)
                .sorted(java.util.Comparator.reverseOrder()).toList();
    }

    // ------------------------------------------------------------------ entitlements (internal)

    @Transactional(readOnly = true)
    public Map<String, Object> entitlements(UUID tenantId) {
        Optional<Sub> s = rows.current(tenantId, false);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tenantId", tenantId);
        if (s.isEmpty()) {
            m.put("subscribed", false);
            m.put("features", List.of());
            return m;
        }
        m.put("subscribed", true);
        m.put("status", s.get().effectiveStatus(SubscriptionService.today()));
        m.put("policy", s.get().policy());
        m.put("endsOn", s.get().endsOn());
        m.put("graceEndsOn", s.get().graceEndsOn());
        m.put("features", rows.features(s.get().id()));
        return m;
    }

    // ------------------------------------------------------------------ helpers

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static Instant ts(ResultSet rs, int col) throws SQLException {
        var t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }
}
