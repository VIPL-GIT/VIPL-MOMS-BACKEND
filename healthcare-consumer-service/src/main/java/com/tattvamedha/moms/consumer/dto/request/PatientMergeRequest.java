package com.tattvamedha.moms.consumer.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Retire the path patient (duplicate) into {@code survivorPatientId}. */
public record PatientMergeRequest(@NotNull UUID survivorPatientId, @NotBlank @Size(max = 500) String reason) { }
