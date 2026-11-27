package com.tattvamedha.moms.auth.dto.request;

import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record RequestSelfContactChangeRequest(
        @NotNull DeliveryChannel channel,
        @NotBlank String newValue,
        DeliveryChannel oldVerificationChannel) { }
