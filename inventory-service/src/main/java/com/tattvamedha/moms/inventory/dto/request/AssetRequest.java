package com.tattvamedha.moms.inventory.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** Create / update payload for Asset. Scope (tenant, hospital) is never accepted from the client. */
public record AssetRequest(
        @NotBlank(message = "Asset tag is required") @Size(max = 40, message = "Asset tag must be at most 40 characters") String assetTag,
        @NotBlank(message = "Name is required") @Size(max = 200, message = "Name must be at most 200 characters") String name,
        @NotBlank(message = "Category is required") @Size(max = 80, message = "Category must be at most 80 characters") String category,
        @Size(max = 150, message = "Manufacturer must be at most 150 characters") String manufacturer,
        @Size(max = 100, message = "Model must be at most 100 characters") String model,
        @Size(max = 100, message = "Serial number must be at most 100 characters") String serialNumber,
        UUID departmentId,
        @Size(max = 200, message = "Location must be at most 200 characters") String location,
        @PastOrPresent(message = "Purchase date cannot be in the future") LocalDate purchaseDate,
        @DecimalMin(value = "0", message = "Purchase cost must be at least 0") @Digits(integer = 12, fraction = 2, message = "Purchase cost has too many digits") BigDecimal purchaseCost,
        LocalDate warrantyUntil,
        @Size(max = 150, message = "Amc vendor must be at most 150 characters") String amcVendor,
        LocalDate amcUntil,
        LocalDate nextMaintenanceDate,
        LocalDate calibrationDueDate) {
}
