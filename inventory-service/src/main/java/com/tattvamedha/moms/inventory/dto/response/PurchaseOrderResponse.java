package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.inventory.entity.enums.PurchaseOrderStatus;

/** API representation of Purchase order. */
public record PurchaseOrderResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String poNumber,
        UUID supplierId,
        UUID storeId,
        UUID requisitionId,
        LocalDate expectedDeliveryDate,
        PurchaseOrderStatus status,
        BigDecimal subtotal,
        BigDecimal taxAmount,
        BigDecimal totalAmount,
        UUID createdByStaff,
        UUID approvedBy,
        Instant approvedAt,
        Instant sentAt,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
