package com.tattvamedha.moms.admission.dto.request;

import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Ward with a mandatory reason trail. */
public record WardStatusRequest(
        @NotNull(message = "Status is required") WardStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
