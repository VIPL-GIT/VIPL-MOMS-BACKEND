package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Self-service profile edit. */
public record UpdateProfileRequest(@NotBlank @Size(max = 200) String displayName) { }
