package com.tattvamedha.moms.auth.dto.request;

import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import jakarta.validation.constraints.NotBlank;

/** Password reset OTP request using only a verified contact. */
public record PasswordResetOtpRequest(
        @NotBlank String identifier,
        DeliveryChannel channel) { }
