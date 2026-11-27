package com.tattvamedha.moms.hospital.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Activate or deactivate (soft delete) a facility record. */
public record ActiveStatusRequest(@NotNull Boolean active, @Size(max = 500) String reason) { }
