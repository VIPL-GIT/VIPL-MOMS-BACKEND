package com.tattvamedha.moms.inventory.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.inventory.entity.enums.MaintenanceType;

/** Create / update payload for Maintenance record. Scope (tenant, hospital) is never accepted from the client. */
public record MaintenanceRecordRequest(
        @NotNull(message = "Asset is required") UUID assetId,
        @NotNull(message = "Maintenance type is required") MaintenanceType maintenanceType,
        @NotNull(message = "Performed on is required") @PastOrPresent(message = "Performed on cannot be in the future") LocalDate performedOn,
        @NotBlank(message = "Performed by is required") @Size(max = 150, message = "Performed by must be at most 150 characters") String performedBy,
        @Size(max = 2000, message = "Findings must be at most 2000 characters") String findings,
        @DecimalMin(value = "0", message = "Cost must be at least 0") @Digits(integer = 10, fraction = 2, message = "Cost has too many digits") BigDecimal cost,
        LocalDate nextDueDate) {
}
