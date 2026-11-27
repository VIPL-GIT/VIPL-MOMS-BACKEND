package com.tattvamedha.moms.medicine.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Medicine ingredient. */
public record MedicineIngredientResponse(
        UUID id,
        UUID tenantId,
        UUID medicineId,
        String ingredientName,
        String amount,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
