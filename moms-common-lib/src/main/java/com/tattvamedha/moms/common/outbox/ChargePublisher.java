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
            Instant chargedAt) {
    }

    public record ChargeCancellation(UUID tenantId, UUID hospitalId, String sourceType, UUID sourceId, String reason) {
    }

    public record ChargeEncounterLink(UUID tenantId, UUID hospitalId, String sourceType, UUID sourceId, UUID encounterId) {
    }
}
