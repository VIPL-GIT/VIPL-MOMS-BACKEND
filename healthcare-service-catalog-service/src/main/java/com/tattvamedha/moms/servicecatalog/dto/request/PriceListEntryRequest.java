package com.tattvamedha.moms.servicecatalog.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.servicecatalog.entity.enums.TariffClass;

/** Create / update payload for Tariff price. Scope (tenant, hospital) is never accepted from the client. */
public record PriceListEntryRequest(
        @NotNull(message = "Service is required") UUID serviceId,
        @NotNull(message = "Tariff class is required") TariffClass tariffClass,
        @NotNull(message = "Price is required") @DecimalMin(value = "0", message = "Price must be at least 0") @Digits(integer = 10, fraction = 2, message = "Price has too many digits") BigDecimal price,
        @NotNull(message = "Effective from is required") LocalDate effectiveFrom,
        LocalDate effectiveTo) {
}
