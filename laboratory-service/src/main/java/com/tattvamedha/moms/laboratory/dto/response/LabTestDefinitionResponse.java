package com.tattvamedha.moms.laboratory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.entity.enums.SpecimenType;

/** API representation of Lab test. */
public record LabTestDefinitionResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        String name,
        UUID serviceId,
        LabSection section,
        SpecimenType specimenType,
        String container,
        Integer turnaroundHours,
        String method,
        MasterStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
