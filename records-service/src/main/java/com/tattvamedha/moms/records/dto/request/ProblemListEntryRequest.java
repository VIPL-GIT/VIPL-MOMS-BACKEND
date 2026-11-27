package com.tattvamedha.moms.records.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** Create / update payload for Problem. Scope (tenant, hospital) is never accepted from the client. */
public record ProblemListEntryRequest(
        @NotNull(message = "Patient is required") UUID patientId,
        @Size(max = 10, message = "Icd10 code must be at most 10 characters") @Pattern(regexp = "^[A-Z][0-9]{2}(\\.[0-9A-Z]{1,4})?$", message = "Enter a valid ICD-10 code") String icd10Code,
        @NotBlank(message = "Description is required") @Size(max = 500, message = "Description must be at most 500 characters") String description,
        @PastOrPresent(message = "Onset date cannot be in the future") LocalDate onsetDate,
        @PastOrPresent(message = "Resolved date cannot be in the future") LocalDate resolvedDate,
        @Size(max = 1000, message = "Notes must be at most 1000 characters") String notes) {
}
