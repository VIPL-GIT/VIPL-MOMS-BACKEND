package com.tattvamedha.moms.pharmacy.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.pharmacy.entity.enums.StockTxnType;

/** API representation of Stock transaction. */
public record StockTransactionResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID batchId,
        StockTxnType transactionType,
        Integer quantity,
        Integer balanceAfter,
        String referenceType,
        UUID referenceId,
        String reason,
        UUID performedBy,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
