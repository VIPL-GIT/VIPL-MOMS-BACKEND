package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Stock balance. */
public record StockBalanceResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID storeId,
        UUID itemId,
        String batchNumber,
        LocalDate expiryDate,
        Integer quantity,
        BigDecimal unitCost,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
