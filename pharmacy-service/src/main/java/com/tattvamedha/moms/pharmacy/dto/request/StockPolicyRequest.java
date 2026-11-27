package com.tattvamedha.moms.pharmacy.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** Create / update payload for Reorder policy. Scope (tenant, hospital) is never accepted from the client. */
public record StockPolicyRequest(
        @NotNull(message = "Store is required") UUID storeId,
        @NotNull(message = "Medicine is required") UUID medicineId,
        @NotBlank(message = "Medicine name is required") @Size(max = 200, message = "Medicine name must be at most 200 characters") String medicineName,
        @NotNull(message = "Reorder level is required") @Min(value = 0, message = "Reorder level must be at least 0") Integer reorderLevel,
        @Min(value = 0, message = "Maximum level must be at least 0") Integer maximumLevel) {
}
