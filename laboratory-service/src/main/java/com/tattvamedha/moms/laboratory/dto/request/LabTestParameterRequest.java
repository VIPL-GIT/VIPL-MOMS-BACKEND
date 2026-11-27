package com.tattvamedha.moms.laboratory.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.laboratory.entity.enums.ResultType;

/** Create / update payload for Test parameter. Scope (tenant, hospital) is never accepted from the client. */
public record LabTestParameterRequest(
        @NotNull(message = "Test definition is required") UUID testDefinitionId,
        @NotBlank(message = "Code is required") @Size(max = 40, message = "Code must be at most 40 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 200, message = "Name must be at most 200 characters") String name,
        @Size(max = 40, message = "Unit must be at most 40 characters") String unit,
        @NotNull(message = "Result type is required") ResultType resultType,
        @Digits(integer = 8, fraction = 4, message = "Reference low has too many digits") BigDecimal referenceLow,
        @Digits(integer = 8, fraction = 4, message = "Reference high has too many digits") BigDecimal referenceHigh,
        @Digits(integer = 8, fraction = 4, message = "Critical low has too many digits") BigDecimal criticalLow,
        @Digits(integer = 8, fraction = 4, message = "Critical high has too many digits") BigDecimal criticalHigh,
        @Size(max = 200, message = "Reference text must be at most 200 characters") String referenceText,
        @NotNull(message = "Sort order is required") @Min(value = 0, message = "Sort order must be at least 0") @Max(value = 999, message = "Sort order must be at most 999") Integer sortOrder) {
}
