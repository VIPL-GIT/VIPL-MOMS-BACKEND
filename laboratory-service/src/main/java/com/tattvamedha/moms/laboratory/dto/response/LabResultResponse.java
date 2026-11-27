package com.tattvamedha.moms.laboratory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.laboratory.entity.enums.ResultFlag;

/** API representation of Lab result. */
public record LabResultResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID labOrderId,
        UUID parameterId,
        String parameterName,
        String unit,
        BigDecimal numericValue,
        String textValue,
        String referenceRange,
        ResultFlag flag,
        String comment,
        Integer sortOrder,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
