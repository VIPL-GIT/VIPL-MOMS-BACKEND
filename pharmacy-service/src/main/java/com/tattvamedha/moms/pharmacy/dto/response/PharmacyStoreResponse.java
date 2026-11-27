package com.tattvamedha.moms.pharmacy.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreStatus;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreType;

/** API representation of Pharmacy store. */
public record PharmacyStoreResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        String name,
        StoreType storeType,
        String location,
        String drugLicenseNumber,
        StoreStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
