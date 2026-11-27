package com.tattvamedha.moms.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CompletePasswordResetRequest(
        @NotBlank String resetToken,
        @NotBlank @Size(min = 12, max = 128) String newPassword,
        @NotBlank String confirmPassword) { }
