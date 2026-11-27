package com.tattvamedha.moms.consumer.dto.response;

import com.tattvamedha.moms.consumer.entity.enums.RegistrationType;
import java.time.Instant;
import java.util.UUID;

/** A patient as seen from one hospital: enterprise identity plus that hospital's registration (MRN). */
public record PatientView(
        PatientResponse patient,
        UUID registrationId,
        String mrn,
        RegistrationType registrationType,
        Instant registeredAt) {
}
