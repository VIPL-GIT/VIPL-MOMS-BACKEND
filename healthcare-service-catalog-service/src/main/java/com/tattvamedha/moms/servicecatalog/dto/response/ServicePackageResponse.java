package com.tattvamedha.moms.servicecatalog.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;

/** API representation of Service package. */
public record ServicePackageResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        String name,
        String description,
        BigDecimal packagePrice,
        BigDecimal taxPercent,
        Integer validityDays,
        CatalogStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
