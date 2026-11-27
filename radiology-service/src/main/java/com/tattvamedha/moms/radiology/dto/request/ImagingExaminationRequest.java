package com.tattvamedha.moms.radiology.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.radiology.entity.enums.Modality;

/** Create / update payload for Imaging examination. Scope (tenant, hospital) is never accepted from the client. */
public record ImagingExaminationRequest(
        @NotBlank(message = "Code is required") @Size(max = 40, message = "Code must be at most 40 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 200, message = "Name must be at most 200 characters") String name,
        @NotNull(message = "Service is required") UUID serviceId,
        @NotNull(message = "Modality is required") Modality modality,
        @Size(max = 100, message = "Body part must be at most 100 characters") String bodyPart,
        Boolean contrastRequired,
        @Size(max = 1000, message = "Preparation instructions must be at most 1000 characters") String preparationInstructions,
        @Min(value = 5, message = "Duration minutes must be at least 5") @Max(value = 480, message = "Duration minutes must be at most 480") Integer durationMinutes) {
}
