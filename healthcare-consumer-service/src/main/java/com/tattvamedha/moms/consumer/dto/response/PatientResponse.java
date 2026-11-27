package com.tattvamedha.moms.consumer.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.consumer.entity.enums.BloodGroup;
import com.tattvamedha.moms.consumer.entity.enums.Gender;
import com.tattvamedha.moms.consumer.entity.enums.IdentityDocumentType;
import com.tattvamedha.moms.consumer.entity.enums.MaritalStatus;
import com.tattvamedha.moms.consumer.entity.enums.PatientStatus;

/** API representation of Patient. */
public record PatientResponse(
        UUID id,
        UUID tenantId,
        String uhid,
        String firstName,
        String middleName,
        String lastName,
        Gender gender,
        LocalDate dateOfBirth,
        boolean dateOfBirthEstimated,
        BloodGroup bloodGroup,
        MaritalStatus maritalStatus,
        String mobile,
        String alternateMobile,
        String email,
        String abhaNumber,
        String abhaAddress,
        IdentityDocumentType identityDocumentType,
        String identityDocumentLast4,
        String addressLine1,
        String addressLine2,
        String city,
        String district,
        String state,
        String postalCode,
        String country,
        String preferredLanguage,
        String occupation,
        boolean confidential,
        PatientStatus status,
        UUID mergedIntoPatientId,
        Instant deceasedAt,
        Instant createdAt,
        Instant updatedAt,
        UUID photoFileId,
        long version) {
}
