package com.tattvamedha.moms.servicecatalog.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;

/** API representation of Tariff price. */
public record PriceListEntryResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID serviceId,
        TariffClass tariffClass,
        BigDecimal price,
        LocalDate effectiveFrom,
        LocalDate effectiveTo,
        CatalogStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
