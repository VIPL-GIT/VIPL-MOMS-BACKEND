package com.tattvamedha.moms.billing.history;

import com.tattvamedha.moms.common.history.HistoryEventsEndpoint;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import com.tattvamedha.moms.common.security.ScopeResolver;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Timeline events owned by billing-service: invoices issued, payments, reversals and refunds.
 * {@code GET /api/v1/billing/internal/history/events} (service token only). Summaries carry no clinical text.
 */
@RestController
@RequestMapping("/api/v1/billing/internal/history")
public class BillingHistoryEndpoint extends HistoryEventsEndpoint {

    static final String SERVICE = "billing-service";

    static final String UNION = """
            SELECT 'INVOICE:' || i.id AS event_key,
                   CASE WHEN i.status = 'CANCELLED' THEN 'INVOICE_CANCELLED' ELSE 'INVOICE_ISSUED' END AS event_type,
                   'BILLING' AS category, i.patient_id, i.patient_name AS patient_name, i.hospital_id, i.encounter_id, i.admission_id,
                   NULL::uuid AS actor_id, NULL AS actor_name, NULL AS actor_role, i.issued_at AS occurred_at, i.created_at AS recorded_at,
                   i.status::text AS status, 'Invoice' AS entity_type, i.id AS entity_id,
                   'Invoice ' || i.invoice_number || ' — ₹' || to_char(i.total_amount, 'FM99999999990.00')
                     || CASE WHEN i.balance_due > 0 AND i.status <> 'CANCELLED' THEN ' (₹' || to_char(i.balance_due, 'FM99999999990.00') || ' due)' ELSE '' END
                     AS summary,
                   i.status <> 'CANCELLED' AS patient_visible
            FROM invoices i WHERE /*SCOPE:i*/ AND i.issued_at IS NOT NULL AND i.status <> 'DRAFT'
            UNION ALL
            SELECT 'PAYMENT:' || p.id, CASE WHEN p.status = 'REVERSED' THEN 'PAYMENT_REVERSED' ELSE 'PAYMENT_RECEIVED' END, 'BILLING',
                   p.patient_id, i.patient_name, p.hospital_id, i.encounter_id, i.admission_id, p.received_by, NULL, 'RECEIVING', p.received_at,
                   p.created_at, p.status::text, 'Payment', p.id,
                   'Payment ' || p.receipt_number || ' — ₹' || to_char(p.amount, 'FM99999999990.00') || ' ('
                     || lower(replace(p.payment_mode, '_', ' ')) || ')' || CASE WHEN p.status = 'REVERSED' THEN ' — reversed' ELSE '' END, TRUE
            FROM payments p JOIN invoices i ON i.id = p.invoice_id WHERE /*SCOPE:p*/
            UNION ALL
            SELECT 'REFUND:' || r.id, 'REFUND_' || r.status, 'BILLING', i.patient_id, i.patient_name, r.hospital_id, i.encounter_id, i.admission_id,
                   NULL::uuid, NULL, NULL, COALESCE(r.paid_at, r.approved_at, r.created_at), r.created_at, r.status::text, 'Refund', r.id,
                   'Refund ' || r.refund_number || ' — ₹' || to_char(r.amount, 'FM99999999990.00') || ' ' || lower(r.status), TRUE
            FROM refunds r JOIN invoices i ON i.id = r.invoice_id WHERE /*SCOPE:i*/
            """;

    public BillingHistoryEndpoint(NamedParameterJdbcTemplate jdbc, ScopeResolver scopes) {
        super(new HistoryQueryRunner(jdbc, SERVICE), UNION, scopes);
    }
}
