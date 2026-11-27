package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.inventory.entity.enums.ItemCategory;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;

/** API representation of Item. */
public record InventoryItemResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        String name,
        ItemCategory category,
        String unitOfMeasure,
        boolean batchTracked,
        Integer reorderLevel,
        Integer reorderQuantity,
        BigDecimal lastPurchasePrice,
        BigDecimal gstPercent,
        String hsnCode,
        MasterStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version,
        java.util.UUID imageFileId) {
}
