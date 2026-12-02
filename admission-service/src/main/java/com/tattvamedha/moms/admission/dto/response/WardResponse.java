package com.tattvamedha.moms.admission.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import com.tattvamedha.moms.admission.entity.enums.WardType;

/** API representation of Ward. */
public record WardResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        String name,
        WardType wardType,
        UUID departmentId,
        String tariffClass,
        UUID bedChargeServiceId,
        String nursingStation,
        WardStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version,
        String areaType,
        UUID areaId,
        String areaLabel) {
}
