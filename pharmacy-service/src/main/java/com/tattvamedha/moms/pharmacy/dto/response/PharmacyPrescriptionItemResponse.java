package com.tattvamedha.moms.pharmacy.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Prescription item. */
public record PharmacyPrescriptionItemResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID prescriptionId,
        UUID prescriptionItemId,
        UUID medicineId,
        String medicineName,
        String dose,
        String route,
        String frequency,
        Integer durationDays,
        String instructions,
        Integer quantityPrescribed,
        Integer quantityDispensed,
        Integer quantityReturned,
        Instant discontinuedAt,
        String discontinueReason,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
