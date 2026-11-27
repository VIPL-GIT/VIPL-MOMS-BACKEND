package com.tattvamedha.moms.auth.dto.response;

import java.time.Instant;
import java.util.UUID;

public record RegistrationOtpVerifiedResponse(
        UUID challengeId,
        String registrationToken,
        Instant expiresAt,
        String nextStep) { }
