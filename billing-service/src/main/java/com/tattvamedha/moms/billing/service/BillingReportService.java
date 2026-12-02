package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 24: financial reports. Each figure has one definition and they are never mixed:
 * <ul>
 *   <li><b>Billed revenue</b> – invoices issued in the period (line amounts after discount), less credit notes issued
 *       in the period. Drafts and cancelled invoices are excluded.</li>
 *   <li><b>Cash collected</b> – payments received (excluding deposit adjustments, which are not new money) plus
 *       deposits received, less refunds paid.</li>
 *   <li><b>Deposits held</b> – unused deposit balances now (a liability, not revenue).</li>
 *   <li><b>Outstanding</b> – what patients owe on issued invoices now; payer receivables separately.</li>
 * </ul>
 * Dates are calendar days in India Standard Time.
 */
@Service
@RequiredArgsConstructor
public class BillingReportService {

    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;
    private final ScopeResolver scopes;

    record Window(Timestamp from, Timestamp to) {
    }

    private Window window(LocalDate from, LocalDate to) {
        LocalDate f = from == null ? LocalDate.now(ZONE) : from;
        LocalDate t = to == null ? f : to;
        if (t.isBefore(f)) {
            throw new BusinessRuleException("REPORT_DATES", "The end date cannot be before the start date.");
        }
        if (f.plusDays(366).isBefore(t)) {
            throw new BusinessRuleException("REPORT_RANGE_TOO_LONG", "Choose a range of at most one year.");
        }
        return new Window(Timestamp.from(f.atStartOfDay(ZONE).toInstant()), Timestamp.from(t.plusDays(1).atStartOfDay(ZONE).toInstant()));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> summary(LocalDate from, LocalDate to) {
        Scope s = scopes.hospitalScope();
        Window w = window(from, to);
        Object[] a = {s.tenantId(), s.hospitalId(), w.from(), w.to()};
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", from == null ? LocalDate.now(ZONE) : from);
        out.put("to", to == null ? (from == null ? LocalDate.now(ZONE) : from) : to);

        Map<String, Object> billed = jdbc.queryForMap("""
                SELECT count(*) AS invoices, coalesce(sum(subtotal), 0) AS taxable_before_discount, coalesce(sum(discount_amount), 0) AS discounts,
                       coalesce(sum(tax_amount), 0) AS tax, coalesce(sum(cgst_amount), 0) AS cgst, coalesce(sum(sgst_amount), 0) AS sgst,
                       coalesce(sum(total_amount), 0) AS invoiced, coalesce(sum(payer_amount), 0) AS payer_share,
                       coalesce(sum(patient_amount), 0) AS patient_share
                FROM invoices WHERE tenant_id = ? AND hospital_id = ? AND status NOT IN ('DRAFT', 'CANCELLED') AND issued_at >= ? AND issued_at < ?""", a);
        BigDecimal credits = jdbc.queryForObject("""
                SELECT coalesce(sum(amount), 0) FROM credit_notes WHERE tenant_id = ? AND hospital_id = ? AND issued_at >= ? AND issued_at < ?""",
                BigDecimal.class, a);
        billed.put("credit_notes", credits);
        billed.put("billed_revenue", ((BigDecimal) billed.get("invoiced")).subtract(credits));
        out.put("billed", billed);

        Map<String, Object> cash = jdbc.queryForMap("""
                SELECT
                  coalesce((SELECT sum(amount) FROM payments WHERE tenant_id = ? AND hospital_id = ? AND status = 'COMPLETED'
                            AND payment_mode NOT IN ('DEPOSIT', 'INSURANCE') AND received_at >= ? AND received_at < ?), 0) AS payments,
                  coalesce((SELECT sum(amount) FROM deposits WHERE tenant_id = ? AND hospital_id = ? AND received_at >= ? AND received_at < ?), 0) AS deposits,
                  coalesce((SELECT sum(amount) FROM refunds WHERE tenant_id = ? AND hospital_id = ? AND status = 'PAID' AND paid_at >= ? AND paid_at < ?), 0) AS refunds,
                  coalesce((SELECT sum(settled_amount) FROM insurance_claims WHERE tenant_id = ? AND hospital_id = ? AND status = 'SETTLED'
                            AND settled_at >= ? AND settled_at < ?), 0) AS payer_settlements,
                  coalesce((SELECT sum(amount) FROM payments WHERE tenant_id = ? AND hospital_id = ? AND status = 'COMPLETED'
                            AND payment_mode = 'DEPOSIT' AND received_at >= ? AND received_at < ?), 0) AS deposits_applied
                """, s.tenantId(), s.hospitalId(), w.from(), w.to(), s.tenantId(), s.hospitalId(), w.from(), w.to(), s.tenantId(), s.hospitalId(),
                w.from(), w.to(), s.tenantId(), s.hospitalId(), w.from(), w.to(), s.tenantId(), s.hospitalId(), w.from(), w.to());
        cash.put("net_cash_collected", ((BigDecimal) cash.get("payments")).add((BigDecimal) cash.get("deposits"))
                .add((BigDecimal) cash.get("payer_settlements")).subtract((BigDecimal) cash.get("refunds")));
        out.put("cash", cash);

        out.put("byPaymentMode", jdbc.queryForList("""
                SELECT payment_mode AS mode, count(*) AS count, sum(amount) AS amount FROM (
                  SELECT payment_mode, amount FROM payments WHERE tenant_id = ? AND hospital_id = ? AND status = 'COMPLETED'
                         AND payment_mode NOT IN ('DEPOSIT') AND received_at >= ? AND received_at < ?
                  UNION ALL
                  SELECT payment_mode, amount FROM deposits WHERE tenant_id = ? AND hospital_id = ? AND received_at >= ? AND received_at < ?) x
                GROUP BY payment_mode ORDER BY payment_mode""", s.tenantId(), s.hospitalId(), w.from(), w.to(), s.tenantId(), s.hospitalId(), w.from(), w.to()));

        out.put("byCategory", jdbc.queryForList("""
                SELECT l.charge_category AS category, count(*) AS lines, sum(l.gross_amount) AS taxable, sum(l.discount_amount) AS discount,
                       sum(coalesce(l.final_tax_amount, l.tax_amount)) AS tax, sum(coalesce(l.final_net_amount, l.net_amount)) AS amount
                FROM invoice_lines l JOIN invoices i ON i.id = l.invoice_id
                WHERE i.tenant_id = ? AND i.hospital_id = ? AND l.active AND i.status NOT IN ('DRAFT', 'CANCELLED') AND i.issued_at >= ? AND i.issued_at < ?
                GROUP BY l.charge_category ORDER BY amount DESC""", a));

        out.put("byVisitType", jdbc.queryForList("""
                SELECT coalesce(ac.account_type, 'UNASSIGNED') AS visit_type, count(*) AS invoices, sum(i.total_amount) AS amount
                FROM invoices i LEFT JOIN billing_accounts ac ON ac.id = i.account_id
                WHERE i.tenant_id = ? AND i.hospital_id = ? AND i.status NOT IN ('DRAFT', 'CANCELLED') AND i.issued_at >= ? AND i.issued_at < ?
                GROUP BY 1 ORDER BY 1""", a));

        out.put("byDepartment", jdbc.queryForList("""
                SELECT c.department_id AS department_id, count(*) AS lines, sum(coalesce(l.final_net_amount, l.net_amount)) AS amount
                FROM invoice_lines l JOIN invoices i ON i.id = l.invoice_id JOIN charges c ON c.id = l.charge_id
                WHERE i.tenant_id = ? AND i.hospital_id = ? AND l.active AND i.status NOT IN ('DRAFT', 'CANCELLED') AND i.issued_at >= ? AND i.issued_at < ?
                GROUP BY c.department_id ORDER BY amount DESC""", a));

        out.put("discounts", jdbc.queryForList("""
                SELECT invoice_number AS "invoiceNumber", patient_name AS "patientName", discount_amount AS amount, discount_percent AS percent,
                       discount_reason AS reason, discount_approval_permission AS permission, discount_approved_at AS "approvedAt"
                FROM invoices WHERE tenant_id = ? AND hospital_id = ? AND discount_amount > 0 AND status NOT IN ('DRAFT', 'CANCELLED')
                       AND issued_at >= ? AND issued_at < ? ORDER BY issued_at""", a));

        Map<String, Object> now = jdbc.queryForMap("""
                SELECT
                  coalesce((SELECT sum(balance_due) FROM invoices WHERE tenant_id = ? AND hospital_id = ? AND status IN ('ISSUED','PARTIALLY_PAID')), 0) AS patient_outstanding,
                  coalesce((SELECT sum(payer_amount - payer_settled_amount) FROM invoices WHERE tenant_id = ? AND hospital_id = ? AND status NOT IN ('DRAFT','CANCELLED')), 0) AS payer_receivable,
                  coalesce((SELECT sum(balance) FROM deposits WHERE tenant_id = ? AND hospital_id = ? AND status = 'ACTIVE'), 0) AS deposits_held,
                  coalesce((SELECT sum(net_amount) FROM charges WHERE tenant_id = ? AND hospital_id = ? AND status = 'UNBILLED'), 0) AS unbilled,
                  coalesce((SELECT sum(net_amount) FROM charges WHERE tenant_id = ? AND hospital_id = ? AND status = 'PENDING'), 0) AS pending_service,
                  (SELECT count(*) FROM billing_accounts WHERE tenant_id = ? AND hospital_id = ? AND account_type = 'IPD' AND status = 'OPEN') AS open_inpatient_accounts,
                  (SELECT count(*) FROM refunds WHERE tenant_id = ? AND hospital_id = ? AND status IN ('REQUESTED','APPROVED')) AS refunds_waiting,
                  (SELECT count(*) FROM invoices WHERE tenant_id = ? AND hospital_id = ? AND discount_status = 'PENDING' AND status = 'DRAFT') AS discounts_waiting,
                  (SELECT count(*) FROM payments WHERE tenant_id = ? AND hospital_id = ? AND reconciliation_status = 'PENDING' AND status = 'COMPLETED') AS unreconciled_payments,
                  (SELECT count(*) FROM billing_accounts WHERE tenant_id = ? AND hospital_id = ? AND late_charge_pending) AS late_charges
                """, s.tenantId(), s.hospitalId(), s.tenantId(), s.hospitalId(), s.tenantId(), s.hospitalId(), s.tenantId(), s.hospitalId(),
                s.tenantId(), s.hospitalId(), s.tenantId(), s.hospitalId(), s.tenantId(), s.hospitalId(), s.tenantId(), s.hospitalId(),
                s.tenantId(), s.hospitalId(), s.tenantId(), s.hospitalId());
        out.put("position", now);
        return out;
    }

    /** Daily collection register: every receipt, deposit and paid refund in the period. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> collections(LocalDate from, LocalDate to) {
        Scope s = scopes.hospitalScope();
        Window w = window(from, to);
        return jdbc.queryForList("""
                SELECT * FROM (
                  SELECT p.received_at AS at, 'PAYMENT' AS kind, p.receipt_number AS number, i.patient_name AS patient, i.patient_uhid AS uhid,
                         p.payment_mode AS mode, p.amount AS amount, p.status AS status, p.reconciliation_status AS reconciliation
                  FROM payments p JOIN invoices i ON i.id = p.invoice_id
                  WHERE p.tenant_id = ? AND p.hospital_id = ? AND p.received_at >= ? AND p.received_at < ?
                  UNION ALL
                  SELECT d.received_at, 'DEPOSIT', d.deposit_number, d.patient_name, NULL, d.payment_mode, d.amount, d.status, d.reconciliation_status
                  FROM deposits d WHERE d.tenant_id = ? AND d.hospital_id = ? AND d.received_at >= ? AND d.received_at < ?
                  UNION ALL
                  SELECT r.paid_at, CASE WHEN r.deposit_id IS NULL THEN 'REFUND' ELSE 'DEPOSIT_REFUND' END, r.refund_number, NULL, NULL,
                         r.refund_mode, -r.amount, r.status, NULL
                  FROM refunds r WHERE r.tenant_id = ? AND r.hospital_id = ? AND r.status = 'PAID' AND r.paid_at >= ? AND r.paid_at < ?
                ) x ORDER BY at LIMIT 5000""", s.tenantId(), s.hospitalId(), w.from(), w.to(), s.tenantId(), s.hospitalId(), w.from(), w.to(),
                s.tenantId(), s.hospitalId(), w.from(), w.to());
    }

    /** Patients who owe money now, oldest first. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> outstanding() {
        Scope s = scopes.hospitalScope();
        return jdbc.queryForList("""
                SELECT i.invoice_number AS "invoiceNumber", i.patient_name AS "patientName", i.patient_uhid AS "uhid", ac.account_number AS "accountNumber",
                       ac.account_type AS "visitType", i.issued_at AS "issuedAt", i.total_amount AS "total", i.balance_due AS "balanceDue",
                       (current_date - (i.issued_at AT TIME ZONE 'Asia/Kolkata')::date) AS "ageDays"
                FROM invoices i LEFT JOIN billing_accounts ac ON ac.id = i.account_id
                WHERE i.tenant_id = ? AND i.hospital_id = ? AND i.status IN ('ISSUED','PARTIALLY_PAID') AND i.balance_due > 0
                ORDER BY i.issued_at LIMIT 2000""", s.tenantId(), s.hospitalId());
    }

    /** Services billed in the period by catalogue code. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> serviceActivity(LocalDate from, LocalDate to) {
        Scope s = scopes.hospitalScope();
        Window w = window(from, to);
        return jdbc.queryForList("""
                SELECT coalesce(c.service_code, '-') AS "serviceCode", min(c.description) AS description, c.charge_category AS category,
                       sum(c.quantity) AS quantity, sum(c.net_amount) AS amount
                FROM charges c WHERE c.tenant_id = ? AND c.hospital_id = ? AND c.status IN ('UNBILLED','BILLED') AND c.charged_at >= ? AND c.charged_at < ?
                GROUP BY c.service_code, c.charge_category ORDER BY amount DESC LIMIT 1000""", s.tenantId(), s.hospitalId(), w.from(), w.to());
    }

    /** CSV of a list of rows (first row's keys as header), for export. */
    public static String csv(List<Map<String, Object>> rows) {
        if (rows.isEmpty()) {
            return "";
        }
        StringBuilder b = new StringBuilder(String.join(",", rows.get(0).keySet())).append("\r\n");
        for (Map<String, Object> r : rows) {
            boolean first = true;
            for (Object v : r.values()) {
                if (!first) {
                    b.append(',');
                }
                first = false;
                String t = v == null ? "" : String.valueOf(v);
                if (t.matches("^[=+\\-@].*") && !(v instanceof Number)) {
                    t = "'" + t; // spreadsheet formula injection guard
                }
                b.append(t.contains(",") || t.contains("\"") || t.contains("\n") ? "\"" + t.replace("\"", "\"\"") + "\"" : t);
            }
            b.append("\r\n");
        }
        return b.toString();
    }
}
