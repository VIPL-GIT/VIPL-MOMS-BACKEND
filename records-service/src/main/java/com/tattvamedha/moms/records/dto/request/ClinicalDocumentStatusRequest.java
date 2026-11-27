package com.tattvamedha.moms.records.dto.request;

import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Clinical document with a mandatory reason trail. */
public record ClinicalDocumentStatusRequest(
        @NotNull(message = "Status is required") RecordStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
