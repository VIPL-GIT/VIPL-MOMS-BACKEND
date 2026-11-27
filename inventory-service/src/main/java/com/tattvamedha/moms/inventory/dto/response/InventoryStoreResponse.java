package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;

/** API representation of Store. */
public record InventoryStoreResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        String name,
        UUID departmentId,
        boolean centralStore,
        MasterStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
