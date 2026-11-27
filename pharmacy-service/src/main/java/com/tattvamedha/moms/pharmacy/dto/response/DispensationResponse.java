package com.tattvamedha.moms.pharmacy.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.pharmacy.entity.enums.DispensationStatus;

/** API representation of Dispensation. */
public record DispensationResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String dispensationNumber,
        UUID prescriptionId,
        UUID storeId,
        UUID patientId,
        Instant dispensedAt,
        UUID dispensedBy,
        BigDecimal totalAmount,
        DispensationStatus status,
        String counsellingNotes,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
