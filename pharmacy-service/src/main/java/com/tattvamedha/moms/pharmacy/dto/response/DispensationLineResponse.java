package com.tattvamedha.moms.pharmacy.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Dispensation line. */
public record DispensationLineResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID dispensationId,
        UUID prescriptionItemId,
        UUID batchId,
        String medicineName,
        String batchNumber,
        LocalDate expiryDate,
        Integer quantity,
        Integer returnedQuantity,
        BigDecimal unitPrice,
        BigDecimal gstPercent,
        BigDecimal lineAmount,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
