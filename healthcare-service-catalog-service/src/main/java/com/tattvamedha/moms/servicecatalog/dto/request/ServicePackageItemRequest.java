package com.tattvamedha.moms.servicecatalog.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** Create / update payload for Package item. Scope (tenant, hospital) is never accepted from the client. */
public record ServicePackageItemRequest(
        @NotNull(message = "Service package is required") UUID servicePackageId,
        @NotNull(message = "Service is required") UUID serviceId,
        @NotNull(message = "Quantity is required") @Min(value = 1, message = "Quantity must be at least 1") @Max(value = 1000, message = "Quantity must be at most 1000") Integer quantity,
        @Size(max = 300, message = "Notes must be at most 300 characters") String notes) {
}
