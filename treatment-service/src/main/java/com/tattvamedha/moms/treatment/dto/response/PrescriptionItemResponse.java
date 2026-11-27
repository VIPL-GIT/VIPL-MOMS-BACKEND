package com.tattvamedha.moms.treatment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.treatment.entity.enums.Route;

/** API representation of Prescription item. */
public record PrescriptionItemResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID prescriptionId,
        UUID medicineId,
        String medicineName,
        String genericName,
        String strength,
        String dosageForm,
        String dose,
        Route route,
        String frequency,
        Integer durationDays,
        Integer quantity,
        Integer dispensedQuantity,
        String instructions,
        Instant discontinuedAt,
        String discontinueReason,
        String administrationTimes,
        Instant startAt,
        Instant stopAt,
        boolean prn,
        String prnInstructions,
        boolean infusion,
        String infusionRate,
        String infusionVolume,
        Instant heldAt,
        String holdReason,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
