package com.tattvamedha.moms.laboratory.dto.request;

import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Lab test with a mandatory reason trail. */
public record LabTestDefinitionStatusRequest(
        @NotNull(message = "Status is required") MasterStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
