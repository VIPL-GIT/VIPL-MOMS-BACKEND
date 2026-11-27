package com.tattvamedha.moms.servicecatalog.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** Create / update payload for Service package. Scope (tenant, hospital) is never accepted from the client. */
public record ServicePackageRequest(
        @NotBlank(message = "Code is required") @Size(max = 40, message = "Code must be at most 40 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 200, message = "Name must be at most 200 characters") String name,
        @Size(max = 1000, message = "Description must be at most 1000 characters") String description,
        @NotNull(message = "Package price is required") @DecimalMin(value = "0", message = "Package price must be at least 0") @Digits(integer = 10, fraction = 2, message = "Package price has too many digits") BigDecimal packagePrice,
        @NotNull(message = "Tax percent is required") @DecimalMin(value = "0", message = "Tax percent must be at least 0") @DecimalMax(value = "28", message = "Tax percent must be at most 28") @Digits(integer = 3, fraction = 2, message = "Tax percent has too many digits") BigDecimal taxPercent,
        @Min(value = 1, message = "Validity days must be at least 1") @Max(value = 3650, message = "Validity days must be at most 3650") Integer validityDays) {
}
