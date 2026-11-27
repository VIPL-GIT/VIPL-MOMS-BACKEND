package com.tattvamedha.moms.treatment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** API representation of Vital signs. */
public record VitalSignResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID encounterId,
        UUID patientId,
        Instant recordedAt,
        BigDecimal temperatureCelsius,
        Integer pulseRate,
        Integer respiratoryRate,
        Integer systolicBp,
        Integer diastolicBp,
        Integer spo2Percent,
        BigDecimal heightCm,
        BigDecimal weightKg,
        BigDecimal bmi,
        Integer painScore,
        Integer bloodGlucoseMgDl,
        String notes,
        UUID recordedBy,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
