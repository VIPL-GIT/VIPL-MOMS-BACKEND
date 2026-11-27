package com.tattvamedha.moms.records.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.records.entity.enums.AllergyCategory;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.entity.enums.Severity;
import com.tattvamedha.moms.records.entity.enums.Verification;

/** API representation of Allergy. */
public record PatientAllergyResponse(
        UUID id,
        UUID tenantId,
        UUID patientId,
        String allergen,
        AllergyCategory category,
        UUID medicineId,
        String reaction,
        Severity severity,
        Verification verification,
        LocalDate onsetDate,
        String notes,
        UUID recordedHospitalId,
        RecordStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
