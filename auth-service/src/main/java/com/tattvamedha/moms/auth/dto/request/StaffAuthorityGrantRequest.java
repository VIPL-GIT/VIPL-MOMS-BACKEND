package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Single fine-grained authority managed by Administration Service for a staff identity. */
public record StaffAuthorityGrantRequest(
        @NotBlank @Size(max = 160) String authorityCode
) {}
