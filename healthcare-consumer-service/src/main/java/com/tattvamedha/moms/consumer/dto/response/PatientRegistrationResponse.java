package com.tattvamedha.moms.consumer.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.consumer.entity.enums.RegistrationStatus;
import com.tattvamedha.moms.consumer.entity.enums.RegistrationType;

/** API representation of Patient registration. */
public record PatientRegistrationResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID patientId,
        String mrn,
        RegistrationType registrationType,
        Instant registeredAt,
        RegistrationStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
