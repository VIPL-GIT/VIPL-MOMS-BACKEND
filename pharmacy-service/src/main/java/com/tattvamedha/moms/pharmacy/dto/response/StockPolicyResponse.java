package com.tattvamedha.moms.pharmacy.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Reorder policy. */
public record StockPolicyResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID storeId,
        UUID medicineId,
        String medicineName,
        Integer reorderLevel,
        Integer maximumLevel,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
