package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Requisition line. */
public record PurchaseRequisitionLineResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID requisitionId,
        UUID itemId,
        Integer quantity,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
