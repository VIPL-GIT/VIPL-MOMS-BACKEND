package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.inventory.entity.enums.AssetStatus;

/** API representation of Asset. */
public record AssetResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String assetTag,
        String name,
        String category,
        String manufacturer,
        String model,
        String serialNumber,
        UUID departmentId,
        String location,
        LocalDate purchaseDate,
        BigDecimal purchaseCost,
        LocalDate warrantyUntil,
        String amcVendor,
        LocalDate amcUntil,
        LocalDate nextMaintenanceDate,
        LocalDate calibrationDueDate,
        AssetStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
