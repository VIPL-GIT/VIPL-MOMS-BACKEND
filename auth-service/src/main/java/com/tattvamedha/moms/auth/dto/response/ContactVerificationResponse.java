package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.DeliveryChannel;
import java.time.Instant;

/** Result returned after a stored email or mobile number is verified. */
public record ContactVerificationResponse(
        DeliveryChannel channel,
        String destinationMasked,
        boolean verified,
        Instant verifiedAt,
        String message) { }
