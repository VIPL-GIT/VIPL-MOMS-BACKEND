package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.UserType;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record TokenResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        Instant accessTokenExpiresAt,
        Instant refreshTokenExpiresAt,
        UUID userId,
        String username,
        UserType userType,
        Set<String> authorities,
        UUID sessionId,
        String deviceInstallationId) { }
