package com.tattvamedha.moms.pharmacy.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.pharmacy.entity.enums.RxStatus;

/** API representation of Prescription. */
public record PharmacyPrescriptionResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID prescriptionId,
        String prescriptionNumber,
        UUID encounterId,
        UUID admissionId,
        UUID patientId,
        String patientName,
        String patientUhid,
        UUID prescriberId,
        String prescriberName,
        Instant issuedAt,
        RxStatus status,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
