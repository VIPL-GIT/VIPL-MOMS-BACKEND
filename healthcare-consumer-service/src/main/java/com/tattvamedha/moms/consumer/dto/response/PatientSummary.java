package com.tattvamedha.moms.consumer.dto.response;

import com.tattvamedha.moms.consumer.entity.enums.BloodGroup;
import com.tattvamedha.moms.consumer.entity.enums.Gender;
import com.tattvamedha.moms.consumer.entity.enums.PatientStatus;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Reference projection consumed by other services (appointment, treatment, billing ...) to validate a patient and
 * display a consistent name/UHID/MRN without owning patient data.
 */
public record PatientSummary(
        UUID patientId,
        UUID tenantId,
        UUID hospitalId,
        String uhid,
        String mrn,
        String fullName,
        Gender gender,
        LocalDate dateOfBirth,
        BloodGroup bloodGroup,
        String mobile,
        PatientStatus status) {
}
