package com.tattvamedha.moms.consumer.dto.response;

import com.tattvamedha.moms.consumer.entity.enums.Gender;
import java.util.UUID;

/**
 * Minimal, deliberately limited view returned by tenant-wide lookup and duplicate checks: enough to recognise the
 * person, never clinical or contact details. {@code registeredHere} tells the UI whether to open or register.
 */
public record PatientMatch(
        UUID patientId,
        String uhid,
        String displayName,
        Gender gender,
        Integer birthYear,
        String maskedMobile,
        boolean registeredHere) {
}
