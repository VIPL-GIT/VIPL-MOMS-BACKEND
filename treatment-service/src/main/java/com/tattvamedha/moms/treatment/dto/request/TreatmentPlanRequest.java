package com.tattvamedha.moms.treatment.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** Create / update payload for Treatment plan. Scope (tenant, hospital) is never accepted from the client. */
public record TreatmentPlanRequest(
        @NotNull(message = "Encounter is required") UUID encounterId,
        @NotBlank(message = "Plan is required") @Size(max = 8000, message = "Plan is too long") String plan,
        @Size(max = 2000, message = "Goals must be at most 2000 characters") String goals,
        @NotNull(message = "Start date is required") LocalDate startDate,
        LocalDate endDate) {
}
