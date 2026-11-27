package com.tattvamedha.moms.auth.dto.request;

import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** Requests a registration OTP for a healthcare-user consumer. */
public record ConsumerRegistrationOtpRequest(
        @NotBlank String identifier,
        @NotNull DeliveryChannel channel) { }
