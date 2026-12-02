package com.tattvamedha.moms.common.outbox;

import com.tattvamedha.moms.common.outbox.OutboxService.OutboxMessage;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Posts billable activity to billing-service (Flow I). The idempotency key is derived from the clinical source
 * record ("charge:{sourceType}:{sourceId}"), so redelivery or a double-click can never create a duplicate charge.
 * Reversals use a distinct key and a negative-effect operation on the billing side.
 */
public class ChargePublisher {

    public static final String PATH = "/api/v1/billing/internal/charges";

    private final OutboxService outbox;

    public ChargePublisher(OutboxService outbox) {
        this.outbox = outbox;
    }

    public void post(ChargeRequest charge) {
        outbox.enqueue(new OutboxMessage("CHARGE_POSTED", charge.sourceType(), charge.sourceId(), "billing-service",
                PATH, charge.tenantId(), charge.hospitalId(), charge.idempotencyKey(), charge));
    }

    public void cancel(UUID tenantId, UUID hospitalId, String sourceType, UUID sourceId, String reason) {
        var body = new ChargeCancellation(tenantId, hospitalId, sourceType, sourceId, reason);
        outbox.enqueue(new OutboxMessage("CHARGE_CANCELLED", sourceType, sourceId, "billing-service",
                PATH + "/cancellations", tenantId, hospitalId, "charge-cancel:" + sourceType + ":" + sourceId, body));
    }

    /**
     * Tells billing which encounter a source's charges belong to. Used when an OPD encounter is opened from an
     * appointment: the consultation fee was charged at booking, before the encounter existed.
     */
    public void linkEncounter(UUID tenantId, UUID hospitalId, String sourceType, UUID sourceId, UUID encounterId) {
        var body = new ChargeEncounterLink(tenantId, hospitalId, sourceType, sourceId, encounterId);
        outbox.enqueue(new OutboxMessage("CHARGE_ENCOUNTER_LINKED", sourceType, sourceId, "billing-service",
                PATH + "/encounter-links", tenantId, hospitalId,
                "charge-link:" + sourceType + ":" + sourceId + ":" + encounterId, body));
    }

    /**
     * Phase 24: the department confirms the service was performed (lab sample collected, imaging study performed). Billing
     * holds such charges as pending when the hospital bills diagnostics on performance rather than at order.
     */
    public void confirmPerformed(UUID tenantId, UUID hospitalId, String sourceType, UUID sourceId, Instant performedAt) {
        var body = new ChargeConfirmation(tenantId, hospitalId, sourceType, sourceId, performedAt);
        outbox.enqueue(new OutboxMessage("CHARGE_SERVICE_PERFORMED", sourceType, sourceId, "billing-service",
                PATH + "/confirmations", tenantId, hospitalId, "charge-confirm:" + sourceType + ":" + sourceId, body));
    }

    /** Phase 24: opens the IPD billing account when a patient is admitted (room charges are computed from it). */
    public void openAdmissionAccount(UUID tenantId, UUID hospitalId, UUID admissionId, UUID patientId, String patientName,
                                     String patientUhid, Instant admittedAt) {
        var body = new AdmissionAccount(tenantId, hospitalId, admissionId, patientId, patientName, patientUhid, admittedAt);
        outbox.enqueue(new OutboxMessage("BILLING_ACCOUNT_OPENED", "Admission", admissionId, "billing-service",
                "/api/v1/billing/internal/accounts/admissions", tenantId, hospitalId, "account-open:" + admissionId, body));
    }

    public static String key(String sourceType, UUID sourceId) {
        return "charge:" + sourceType + ":" + sourceId;
    }

    /** Contract shared by producers and billing-service's internal charge endpoint. */
    public record ChargeRequest(
            String idempotencyKey,
            UUID tenantId,
            UUID hospitalId,
            UUID patientId,
            String patientName,
            String patientUhid,
            UUID encounterId,
            UUID admissionId,
            String sourceService,
            String sourceType,
            UUID sourceId,
            UUID serviceId,
            String serviceCode,
            String description,
            String chargeCategory,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal taxPercent,
            String hsnSacCode,
            boolean discountAllowed,
            UUID departmentId,
            UUID orderedByStaffId,
            Instant chargedAt,
            String creditsIdempotencyKey) {

        /** Phase 24 added {@code creditsIdempotencyKey}; producers that post ordinary charges keep using this form. */
        public ChargeRequest(String idempotencyKey, UUID tenantId, UUID hospitalId, UUID patientId, String patientName,
                             String patientUhid, UUID encounterId, UUID admissionId, String sourceService, String sourceType,
                             UUID sourceId, UUID serviceId, String serviceCode, String description, String chargeCategory,
                             BigDecimal quantity, BigDecimal unitPrice, BigDecimal taxPercent, String hsnSacCode,
                             boolean discountAllowed, UUID departmentId, UUID orderedByStaffId, Instant chargedAt) {
            this(idempotencyKey, tenantId, hospitalId, patientId, patientName, patientUhid, encounterId, admissionId, sourceService,
                    sourceType, sourceId, serviceId, serviceCode, description, chargeCategory, quantity, unitPrice, taxPercent,
                    hsnSacCode, discountAllowed, departmentId, orderedByStaffId, chargedAt, null);
        }
    }

    public record ChargeCancellation(UUID tenantId, UUID hospitalId, String sourceType, UUID sourceId, String reason) {
    }

    public record ChargeConfirmation(UUID tenantId, UUID hospitalId, String sourceType, UUID sourceId, Instant performedAt) {
    }

    public record AdmissionAccount(UUID tenantId, UUID hospitalId, UUID admissionId, UUID patientId, String patientName,
                                   String patientUhid, Instant admittedAt) {
    }

    public record ChargeEncounterLink(UUID tenantId, UUID hospitalId, String sourceType, UUID sourceId, UUID encounterId) {
    }
}
