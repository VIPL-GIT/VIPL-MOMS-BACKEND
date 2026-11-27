package com.tattvamedha.moms.laboratory.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.SpecimenType;

/** Create / update payload for Lab test. Scope (tenant, hospital) is never accepted from the client. */
public record LabTestDefinitionRequest(
        @NotBlank(message = "Code is required") @Size(max = 40, message = "Code must be at most 40 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 200, message = "Name must be at most 200 characters") String name,
        @NotNull(message = "Service is required") UUID serviceId,
        @NotNull(message = "Section is required") LabSection section,
        @NotNull(message = "Specimen type is required") SpecimenType specimenType,
        @Size(max = 80, message = "Container must be at most 80 characters") String container,
        @Min(value = 1, message = "Turnaround hours must be at least 1") @Max(value = 720, message = "Turnaround hours must be at most 720") Integer turnaroundHours,
        @Size(max = 200, message = "Method must be at most 200 characters") String method) {
}
