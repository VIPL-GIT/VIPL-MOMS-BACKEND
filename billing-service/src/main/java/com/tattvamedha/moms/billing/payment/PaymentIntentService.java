package com.tattvamedha.moms.billing.payment;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payment intents for online appointment booking. Only the MOCK provider exists: it lets the patient choose a
 * successful or failed payment and moves no money. Every state change is idempotent and audited.
 */
@Service
public class PaymentIntentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentIntentService.class);
    public static final String PROVIDER = "MOCK";

    private final JdbcTemplate jdbc;
    private final AuditPublisher audit;
    private final String currency;

    public PaymentIntentService(JdbcTemplate jdbc, AuditPublisher audit, @Value("${moms.payments.currency:INR}") String currency) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.currency = currency;
    }

    public record CreateIntent(UUID appointmentId, UUID patientId, UUID userId, BigDecimal amount, String description, Instant expiresAt) {
    }

    /** Creates the appointment's payment intent, or returns its live one (retries never create a second charge). */
    @Transactional
    public Map<String, Object> create(UUID tenantId, UUID hospitalId, CreateIntent r) {
        if (r.appointmentId() == null || r.patientId() == null || r.userId() == null) {
            throw new BusinessRuleException("PAYMENT_DETAILS_MISSING", "Appointment, patient and account are required.");
        }
        if (r.amount() == null || r.amount().signum() <= 0) {
            throw new BusinessRuleException("PAYMENT_AMOUNT_INVALID", "There is nothing to pay for this booking.");
        }
        // Serialize per appointment so two concurrent requests cannot both create an intent.
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", Object.class, "payment-intent:" + r.appointmentId());
        List<Map<String, Object>> live = jdbc.queryForList("SELECT id FROM payment_intents WHERE appointment_id = ? "
                + "AND status IN ('CREATED','SUCCEEDED','REFUNDED')", r.appointmentId());
        if (!live.isEmpty()) {
            return view((UUID) live.get(0).get("id"));
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO payment_intents (id, tenant_id, hospital_id, appointment_id, patient_id, user_id, amount, currency, description,
                  provider, status, expires_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'CREATED', ?)""",
                id, tenantId, hospitalId, r.appointmentId(), r.patientId(), r.userId(), r.amount(), currency,
                r.description() == null ? null : r.description().substring(0, Math.min(200, r.description().length())), PROVIDER,
                r.expiresAt() == null ? null : java.sql.Timestamp.from(r.expiresAt()));
        audit.record(tenantId, hospitalId, AuditCategory.DATA_CHANGE, "PAYMENT_INTENT_CREATED", "PaymentIntent", id, r.patientId(),
                "Online payment " + r.amount() + " " + currency + " for appointment " + r.appointmentId() + " (" + PROVIDER + ")");
        log.info("Payment intent created id={} appointmentId={} provider={}", id, r.appointmentId(), PROVIDER);
        return view(id);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> view(UUID id) {
        List<Map<String, Object>> rows = jdbc.query("SELECT * FROM payment_intents WHERE id = ?", (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("intentId", rs.getObject("id", UUID.class));
            m.put("appointmentId", rs.getObject("appointment_id", UUID.class));
            m.put("amount", rs.getBigDecimal("amount"));
            m.put("currency", rs.getString("currency"));
            m.put("description", rs.getString("description"));
            m.put("provider", rs.getString("provider"));
            m.put("status", effectiveStatus(rs.getString("status"), rs.getTimestamp("expires_at")));
            m.put("reference", rs.getString("reference"));
            m.put("refundReference", rs.getString("refund_reference"));
            m.put("failureReason", rs.getString("failure_reason"));
            m.put("expiresAt", rs.getTimestamp("expires_at") == null ? null : rs.getTimestamp("expires_at").toInstant().toString());
            m.put("completedAt", rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant().toString());
            return m;
        }, id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment not found.");
        return rows.get(0);
    }

    private static String effectiveStatus(String status, java.sql.Timestamp expires) {
        if (("CREATED".equals(status) || "FAILED".equals(status)) && expires != null && expires.toInstant().isBefore(Instant.now())) {
            return "EXPIRED";
        }
        return status;
    }

    /**
     * The mock gateway's result. Only the account that started the payment can complete it; a successful intent stays
     * successful (repeating the call changes nothing), a failed one can be retried until it expires.
     */
    @Transactional
    public Map<String, Object> completeMock(UUID id, UUID userId, boolean success) {
        Map<String, Object> row = lock(id);
        if (!userId.equals(row.get("user_id"))) throw new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment not found.");
        String status = effectiveStatus((String) row.get("status"), (java.sql.Timestamp) row.get("expires_at"));
        if ("SUCCEEDED".equals(status) || "REFUNDED".equals(status)) return view(id);
        if ("EXPIRED".equals(status)) {
            jdbc.update("UPDATE payment_intents SET status = 'EXPIRED', updated_at = NOW(), version = version + 1 WHERE id = ?", id);
            throw new BusinessRuleException("PAYMENT_EXPIRED", "The time to pay has run out. Please book again.");
        }
        UUID tenant = (UUID) row.get("tenant_id");
        UUID hospital = (UUID) row.get("hospital_id");
        if (success) {
            String reference = "MOCK-" + id.toString().substring(0, 8).toUpperCase();
            jdbc.update("UPDATE payment_intents SET status = 'SUCCEEDED', reference = ?, failure_reason = NULL, attempts = attempts + 1, "
                    + "completed_at = NOW(), updated_at = NOW(), version = version + 1 WHERE id = ?", reference, id);
            audit.record(tenant, hospital, AuditCategory.DATA_CHANGE, "PAYMENT_SUCCEEDED", "PaymentIntent", id, (UUID) row.get("patient_id"),
                    "Mock payment succeeded " + reference);
        } else {
            jdbc.update("UPDATE payment_intents SET status = 'FAILED', failure_reason = 'Declined at the mock gateway', attempts = attempts + 1, "
                    + "updated_at = NOW(), version = version + 1 WHERE id = ?", id);
            audit.record(tenant, hospital, AuditCategory.DATA_CHANGE, "PAYMENT_FAILED", "PaymentIntent", id, (UUID) row.get("patient_id"),
                    "Mock payment declined");
        }
        return view(id);
    }

    /** Refunds a successful payment (idempotent). Anything else cannot be refunded. */
    @Transactional
    public Map<String, Object> refund(UUID id, String reason) {
        Map<String, Object> row = lock(id);
        String status = (String) row.get("status");
        if ("REFUNDED".equals(status)) return view(id);
        if (!"SUCCEEDED".equals(status)) {
            throw new InvalidStateTransitionException("Only a completed payment can be refunded.");
        }
        String reference = "MOCK-RF-" + id.toString().substring(0, 8).toUpperCase();
        jdbc.update("UPDATE payment_intents SET status = 'REFUNDED', refund_reference = ?, refunded_at = NOW(), updated_at = NOW(), "
                + "version = version + 1 WHERE id = ?", reference, id);
        audit.record((UUID) row.get("tenant_id"), (UUID) row.get("hospital_id"), AuditCategory.DATA_CHANGE, "PAYMENT_REFUNDED", "PaymentIntent",
                id, (UUID) row.get("patient_id"), "Mock refund " + reference + (reason == null ? "" : ": " + reason));
        return view(id);
    }

    /** Patient-safe view: only the account that started the payment. */
    @Transactional(readOnly = true)
    public Map<String, Object> viewFor(UUID id, UUID userId) {
        List<UUID> owner = jdbc.queryForList("SELECT user_id FROM payment_intents WHERE id = ?", UUID.class, id);
        if (owner.isEmpty() || !owner.get(0).equals(userId)) throw new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment not found.");
        return view(id);
    }

    /** Staff: payments of an appointment in their hospital. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> forAppointment(UUID tenantId, UUID hospitalId, UUID appointmentId) {
        return jdbc.queryForList("SELECT id FROM payment_intents WHERE tenant_id = ? AND hospital_id = ? AND appointment_id = ? ORDER BY created_at",
                UUID.class, tenantId, hospitalId, appointmentId).stream().map(this::view).toList();
    }

    private Map<String, Object> lock(UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM payment_intents WHERE id = ? FOR UPDATE", id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("PAYMENT_NOT_FOUND", "Payment not found.");
        return rows.get(0);
    }
}
