package com.tattvamedha.moms.medicine.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.medicine.entity.enums.DosageForm;
import com.tattvamedha.moms.medicine.entity.enums.MedicineStatus;
import com.tattvamedha.moms.medicine.entity.enums.ScheduleCategory;

/** API representation of Medicine. */
public record MedicineResponse(
        UUID id,
        UUID tenantId,
        String medicineCode,
        String name,
        String genericName,
        String brandName,
        String manufacturer,
        String strength,
        DosageForm dosageForm,
        String unitOfIssue,
        ScheduleCategory scheduleCategory,
        boolean controlledSubstance,
        boolean highAlert,
        boolean requiresColdChain,
        String hsnCode,
        BigDecimal gstPercent,
        BigDecimal mrp,
        UUID billingServiceId,
        String warnings,
        MedicineStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID imageFileId) {
}
