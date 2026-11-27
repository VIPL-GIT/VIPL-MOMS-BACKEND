package com.tattvamedha.moms.consumer.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.consumer.entity.enums.ContactType;
import com.tattvamedha.moms.consumer.entity.enums.Relationship;

/** API representation of Patient contact. */
public record PatientContactResponse(
        UUID id,
        UUID tenantId,
        UUID patientId,
        ContactType contactType,
        String fullName,
        Relationship relationship,
        String mobile,
        String email,
        String address,
        boolean legalGuardian,
        boolean primaryContact,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
