package com.tattvamedha.moms.auth.dto.request;

import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import jakarta.validation.constraints.NotBlank;

/**
 * Requests a login OTP. For an email or mobile identifier, the channel is
 * inferred and that contact must already be verified. For a username, channel
 * is optional; the service selects a verified mobile first, then verified email.
 */
public record RequestOtpRequest(
        @NotBlank String identifier,
        DeliveryChannel channel) { }
