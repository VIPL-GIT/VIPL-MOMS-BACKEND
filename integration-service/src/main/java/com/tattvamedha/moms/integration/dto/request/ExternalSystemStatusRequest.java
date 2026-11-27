package com.tattvamedha.moms.integration.dto.request;

import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for External system with a mandatory reason trail. */
public record ExternalSystemStatusRequest(
        @NotNull(message = "Status is required") IntegrationStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
