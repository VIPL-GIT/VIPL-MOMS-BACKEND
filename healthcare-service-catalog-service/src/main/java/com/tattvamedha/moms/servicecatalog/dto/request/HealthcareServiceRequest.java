package com.tattvamedha.moms.servicecatalog.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.servicecatalog.entity.enums.ServiceType;

/** Create / update payload for Healthcare service. Scope (tenant, hospital) is never accepted from the client. */
public record HealthcareServiceRequest(
        @NotBlank(message = "Code is required") @Size(max = 40, message = "Code must be at most 40 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 200, message = "Name must be at most 200 characters") String name,
        @NotNull(message = "Category is required") UUID categoryId,
        @NotNull(message = "Service type is required") ServiceType serviceType,
        UUID departmentId,
        @Size(max = 1000, message = "Description must be at most 1000 characters") String description,
        @NotNull(message = "Base price is required") @DecimalMin(value = "0", message = "Base price must be at least 0") @Digits(integer = 10, fraction = 2, message = "Base price has too many digits") BigDecimal basePrice,
        @NotNull(message = "Tax percent is required") @DecimalMin(value = "0", message = "Tax percent must be at least 0") @DecimalMax(value = "28", message = "Tax percent must be at most 28") @Digits(integer = 3, fraction = 2, message = "Tax percent has too many digits") BigDecimal taxPercent,
        @Size(max = 12, message = "Hsn sac code must be at most 12 characters") @Pattern(regexp = "^[0-9]{4,8}$", message = "HSN/SAC code must be 4-8 digits") String hsnSacCode,
        @Min(value = 0, message = "Duration minutes must be at least 0") @Max(value = 1440, message = "Duration minutes must be at most 1440") Integer durationMinutes,
        Boolean requiresAppointment,
        Boolean requiresConsent,
        Boolean discountAllowed) {
}
