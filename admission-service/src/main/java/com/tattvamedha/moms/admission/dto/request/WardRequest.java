package com.tattvamedha.moms.admission.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.admission.entity.enums.WardType;

/** Create / update payload for Ward. Scope (tenant, hospital) is never accepted from the client. */
public record WardRequest(
        @NotBlank(message = "Code is required") @Size(max = 30, message = "Code must be at most 30 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 150, message = "Name must be at most 150 characters") String name,
        @NotNull(message = "Ward type is required") WardType wardType,
        UUID departmentId,
        @NotBlank(message = "Tariff class is required") @Size(max = 30, message = "Tariff class must be at most 30 characters") String tariffClass,
        UUID bedChargeServiceId,
        @Size(max = 100, message = "Nursing station must be at most 100 characters") String nursingStation) {
}
