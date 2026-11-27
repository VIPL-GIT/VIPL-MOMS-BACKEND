package com.tattvamedha.moms.consumer.dto.request;

import com.tattvamedha.moms.consumer.entity.enums.RegistrationType;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Registers a patient already known to the tenant (e.g. at a sibling hospital) at the caller's hospital. */
public record RegisterExistingPatientRequest(
        @NotNull(message = "Patient is required") UUID patientId,
        @NotNull(message = "Registration type is required") RegistrationType registrationType) {
}
