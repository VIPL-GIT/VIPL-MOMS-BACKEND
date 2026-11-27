package com.tattvamedha.moms.radiology.dto.request;

import com.tattvamedha.moms.radiology.entity.enums.MasterStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Imaging examination with a mandatory reason trail. */
public record ImagingExaminationStatusRequest(
        @NotNull(message = "Status is required") MasterStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
