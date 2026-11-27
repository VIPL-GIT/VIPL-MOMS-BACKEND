package com.tattvamedha.moms.records.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.records.entity.enums.AllergyCategory;
import com.tattvamedha.moms.records.entity.enums.Severity;
import com.tattvamedha.moms.records.entity.enums.Verification;

/** Create / update payload for Allergy. Scope (tenant, hospital) is never accepted from the client. */
public record PatientAllergyRequest(
        @NotNull(message = "Patient is required") UUID patientId,
        @NotBlank(message = "Allergen is required") @Size(max = 200, message = "Allergen must be at most 200 characters") String allergen,
        @NotNull(message = "Category is required") AllergyCategory category,
        UUID medicineId,
        @Size(max = 500, message = "Reaction must be at most 500 characters") String reaction,
        @NotNull(message = "Severity is required") Severity severity,
        @NotNull(message = "Verification is required") Verification verification,
        @PastOrPresent(message = "Onset date cannot be in the future") LocalDate onsetDate,
        @Size(max = 1000, message = "Notes must be at most 1000 characters") String notes) {
}
