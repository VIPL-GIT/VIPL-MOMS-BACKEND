package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.inventory.entity.enums.MovementType;

/** API representation of Stock movement. */
public record StockMovementResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID balanceId,
        MovementType movementType,
        Integer quantity,
        Integer balanceAfter,
        String referenceType,
        UUID referenceId,
        UUID issuedToDepartmentId,
        String reason,
        UUID performedBy,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
