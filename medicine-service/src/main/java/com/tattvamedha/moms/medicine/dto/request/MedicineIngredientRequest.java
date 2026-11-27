package com.tattvamedha.moms.medicine.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** Create / update payload for Medicine ingredient. Scope (tenant, hospital) is never accepted from the client. */
public record MedicineIngredientRequest(
        @NotNull(message = "Medicine is required") UUID medicineId,
        @NotBlank(message = "Ingredient name is required") @Size(max = 200, message = "Ingredient name must be at most 200 characters") String ingredientName,
        @Size(max = 60, message = "Amount must be at most 60 characters") String amount) {
}
