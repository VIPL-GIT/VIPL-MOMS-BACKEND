package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.inventory.entity.enums.MaintenanceType;

/** API representation of Maintenance record. */
public record MaintenanceRecordResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID assetId,
        MaintenanceType maintenanceType,
        LocalDate performedOn,
        String performedBy,
        String findings,
        BigDecimal cost,
        LocalDate nextDueDate,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
