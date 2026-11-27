package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.AttemptStatus;
import java.time.Instant;
import java.util.UUID;

public record DeliveryAttemptResponse(
        UUID id,
        int attemptNumber,
        String providerName,
        AttemptStatus status,
        Instant startedAt,
        Instant completedAt,
        String providerMessageId,
        String responseCode,
        String errorMessage,
        Long durationMs) {
}
