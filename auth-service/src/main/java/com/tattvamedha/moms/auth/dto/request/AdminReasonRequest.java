package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Administrator action that only needs an audit reason. */
public record AdminReasonRequest(@NotBlank @Size(max = 500) String reason) { }
