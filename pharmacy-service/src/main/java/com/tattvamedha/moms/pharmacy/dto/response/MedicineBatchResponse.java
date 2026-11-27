package com.tattvamedha.moms.pharmacy.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus;

/** API representation of Medicine batch. */
public record MedicineBatchResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID storeId,
        UUID medicineId,
        String medicineName,
        String batchNumber,
        LocalDate expiryDate,
        Integer quantityOnHand,
        BigDecimal unitCost,
        BigDecimal mrp,
        BigDecimal sellingPrice,
        BigDecimal gstPercent,
        String supplierName,
        Instant receivedAt,
        BatchStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
