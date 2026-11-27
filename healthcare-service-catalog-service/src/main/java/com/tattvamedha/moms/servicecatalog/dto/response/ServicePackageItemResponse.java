package com.tattvamedha.moms.servicecatalog.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Package item. */
public record ServicePackageItemResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID servicePackageId,
        UUID serviceId,
        Integer quantity,
        String notes,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
