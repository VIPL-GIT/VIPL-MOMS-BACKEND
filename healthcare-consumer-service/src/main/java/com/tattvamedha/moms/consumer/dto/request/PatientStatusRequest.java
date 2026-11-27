package com.tattvamedha.moms.consumer.dto.request;

import com.tattvamedha.moms.consumer.entity.enums.PatientStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Patient with a mandatory reason trail. */
public record PatientStatusRequest(
        @NotNull(message = "Status is required") PatientStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
