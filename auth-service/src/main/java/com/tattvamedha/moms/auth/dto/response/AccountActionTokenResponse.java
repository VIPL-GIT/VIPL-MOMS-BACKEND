package com.tattvamedha.moms.auth.dto.response;

import java.time.Instant;
import java.util.UUID;

public record AccountActionTokenResponse(
        UUID userId,
        String token,
        Instant expiresAt,
        String purpose,
        String nextStep) { }
