package com.tattvamedha.moms.billing.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;

/** API representation of Charge. */
public record ChargeResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String idempotencyKey,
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
        BigDecimal grossAmount,
        BigDecimal taxAmount,
        BigDecimal netAmount,
        UUID departmentId,
        UUID orderedByStaffId,
        Instant chargedAt,
        ChargeStatus status,
        UUID reversalOfId,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID accountId,
        String tariffClass,
        String priceSource,
        java.time.LocalDate priceDate,
        String taxBasis,
        Instant periodStart,
        Instant periodEnd,
        UUID creditsChargeId,
        UUID creditNoteId,
        String manualReason,
        Instant confirmedAt) {
}
