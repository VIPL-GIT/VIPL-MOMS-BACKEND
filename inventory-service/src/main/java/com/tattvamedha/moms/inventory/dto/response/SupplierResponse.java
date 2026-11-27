package com.tattvamedha.moms.inventory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;

/** API representation of Supplier. */
public record SupplierResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        String name,
        String gstin,
        String drugLicenseNumber,
        String contactPerson,
        String mobile,
        String email,
        String address,
        Integer paymentTermsDays,
        MasterStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
