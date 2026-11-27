package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.LoginMethod;
import com.tattvamedha.moms.auth.entity.enums.SessionStatus;
import java.time.Instant;
import java.util.UUID;

public record SessionResponse(
        UUID sessionId,
        boolean currentSession,
        LoginMethod loginMethod,
        String deviceName,
        String deviceType,
        String platform,
        String ipAddress,
        String userAgent,
        Instant authenticatedAt,
        Instant lastActivityAt,
        Instant expiresAt,
        SessionStatus status) { }
