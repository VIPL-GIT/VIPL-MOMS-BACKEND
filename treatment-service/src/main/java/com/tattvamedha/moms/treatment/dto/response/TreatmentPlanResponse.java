package com.tattvamedha.moms.treatment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Treatment plan. */
public record TreatmentPlanResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID encounterId,
        UUID patientId,
        String plan,
        String goals,
        LocalDate startDate,
        LocalDate endDate,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
