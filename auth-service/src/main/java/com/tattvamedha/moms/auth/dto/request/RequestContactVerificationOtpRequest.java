package com.tattvamedha.moms.auth.dto.request;

import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import jakarta.validation.constraints.NotNull;

/** Requests verification of the authenticated user's currently stored contact. */
public record RequestContactVerificationOtpRequest(
        @NotNull DeliveryChannel channel) { }
