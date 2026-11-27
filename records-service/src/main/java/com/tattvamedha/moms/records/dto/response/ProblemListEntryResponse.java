package com.tattvamedha.moms.records.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;

/** API representation of Problem. */
public record ProblemListEntryResponse(
        UUID id,
        UUID tenantId,
        UUID patientId,
        String icd10Code,
        String description,
        LocalDate onsetDate,
        LocalDate resolvedDate,
        String notes,
        RecordStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
