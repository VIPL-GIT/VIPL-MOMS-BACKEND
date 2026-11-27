package com.tattvamedha.moms.servicecatalog.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.ServiceType;

/** API representation of Healthcare service. */
public record HealthcareServiceResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        String name,
        UUID categoryId,
        ServiceType serviceType,
        UUID departmentId,
        String description,
        BigDecimal basePrice,
        BigDecimal taxPercent,
        String hsnSacCode,
        Integer durationMinutes,
        boolean requiresAppointment,
        boolean requiresConsent,
        boolean discountAllowed,
        CatalogStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
