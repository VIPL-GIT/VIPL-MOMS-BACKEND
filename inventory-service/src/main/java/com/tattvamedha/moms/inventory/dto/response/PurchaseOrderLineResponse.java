package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of PO line. */
public record PurchaseOrderLineResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID purchaseOrderId,
        UUID itemId,
        Integer quantityOrdered,
        Integer quantityReceived,
        BigDecimal unitPrice,
        BigDecimal gstPercent,
        BigDecimal lineTotal,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
