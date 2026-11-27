package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Goods receipt. */
public record GoodsReceiptResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String grnNumber,
        UUID purchaseOrderId,
        String supplierInvoiceNumber,
        LocalDate supplierInvoiceDate,
        Instant receivedAt,
        UUID receivedBy,
        String remarks,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
