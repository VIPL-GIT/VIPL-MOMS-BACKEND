package com.tattvamedha.moms.auth.dto.response;

import com.tattvamedha.moms.auth.entity.enums.LoginFailureReason;
import com.tattvamedha.moms.auth.entity.enums.LoginMethod;
import java.time.Instant;
import java.util.UUID;

public record LoginAttemptResponse(UUID id, LoginMethod loginMethod, boolean successful,
        LoginFailureReason failureReason, String ipAddress, Instant attemptedAt, String correlationId) { }
