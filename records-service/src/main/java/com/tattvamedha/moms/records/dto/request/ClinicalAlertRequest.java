package com.tattvamedha.moms.records.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.records.entity.enums.AlertType;
import com.tattvamedha.moms.records.entity.enums.Severity;

/** Create / update payload for Clinical alert. Scope (tenant, hospital) is never accepted from the client. */
public record ClinicalAlertRequest(
        @NotNull(message = "Patient is required") UUID patientId,
        @NotNull(message = "Alert type is required") AlertType alertType,
        @NotBlank(message = "Message is required") @Size(max = 500, message = "Message must be at most 500 characters") String message,
        @NotNull(message = "Severity is required") Severity severity,
        LocalDate validUntil) {
}
