package com.tattvamedha.moms.consumer.dto.request;

import com.tattvamedha.moms.consumer.entity.enums.RegistrationType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * New patient registration at the caller's hospital.
 *
 * @param confirmNotDuplicate set to true only after the user reviewed the possible duplicates reported by a previous
 *                            attempt and confirmed this is a different person
 */
public record RegisterPatientRequest(
        @Valid @NotNull(message = "Patient details are required") PatientRequest patient,
        @NotNull(message = "Registration type is required") RegistrationType registrationType,
        Boolean confirmNotDuplicate) {
}
