package com.tattvamedha.moms.treatment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.treatment.entity.enums.PrescriptionStatus;

/** API representation of Prescription. */
public record PrescriptionResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String prescriptionNumber,
        UUID encounterId,
        UUID patientId,
        String patientName,
        String patientUhid,
        UUID prescriberId,
        String prescriberName,
        PrescriptionStatus status,
        Instant issuedAt,
        String notes,
        String allergyOverrideReason,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
