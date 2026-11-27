package com.tattvamedha.moms.consumer.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.consumer.entity.enums.ConsentStatus;
import com.tattvamedha.moms.consumer.entity.enums.ConsentType;
import com.tattvamedha.moms.consumer.entity.enums.Relationship;

/** API representation of Patient consent. */
public record PatientConsentResponse(
        UUID id,
        UUID tenantId,
        UUID patientId,
        UUID recordedHospitalId,
        ConsentType consentType,
        ConsentStatus status,
        String grantedByName,
        Relationship grantedByRelationship,
        String purpose,
        Instant grantedAt,
        LocalDate validUntil,
        Instant withdrawnAt,
        String withdrawalReason,
        String documentReference,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
