package com.tattvamedha.moms.treatment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.treatment.entity.enums.DiagnosisStatus;
import com.tattvamedha.moms.treatment.entity.enums.DiagnosisType;

/** API representation of Diagnosis. */
public record DiagnosisResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID encounterId,
        UUID patientId,
        String icd10Code,
        String description,
        DiagnosisType diagnosisType,
        boolean primaryDiagnosis,
        DiagnosisStatus status,
        String notes,
        UUID supersedesId,
        String amendmentReason,
        UUID amendedBy,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
