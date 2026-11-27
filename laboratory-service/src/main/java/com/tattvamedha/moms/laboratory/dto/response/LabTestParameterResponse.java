package com.tattvamedha.moms.laboratory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.entity.enums.ResultType;

/** API representation of Test parameter. */
public record LabTestParameterResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID testDefinitionId,
        String code,
        String name,
        String unit,
        ResultType resultType,
        BigDecimal referenceLow,
        BigDecimal referenceHigh,
        BigDecimal criticalLow,
        BigDecimal criticalHigh,
        String referenceText,
        Integer sortOrder,
        MasterStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
