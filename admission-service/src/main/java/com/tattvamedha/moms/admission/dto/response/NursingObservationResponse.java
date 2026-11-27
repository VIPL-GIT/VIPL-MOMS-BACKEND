package com.tattvamedha.moms.admission.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.admission.entity.enums.ObservationType;

/** API representation of Nursing observation. */
public record NursingObservationResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID admissionId,
        ObservationType observationType,
        Instant observedAt,
        String summary,
        String details,
        UUID recordedBy,
        String recordedByName,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
