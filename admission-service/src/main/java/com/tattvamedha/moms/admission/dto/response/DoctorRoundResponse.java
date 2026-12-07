package com.tattvamedha.moms.admission.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Doctor round. */
public record DoctorRoundResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID admissionId,
        UUID doctorId,
        String doctorName,
        Instant roundAt,
        String findings,
        String plan,
        com.tattvamedha.moms.admission.entity.enums.RoundType roundType,
        String doctorRelation,
        com.tattvamedha.moms.admission.entity.enums.PatientCondition patientCondition,
        String complaints,
        String assessment,
        String nursingInstructions,
        Instant nextReviewAt,
        UUID recordedBy,
        String recordedByName,
        boolean recordedOnBehalf,
        Instant confirmedAt,
        Instant startedAt,
        UUID roundSessionId,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
