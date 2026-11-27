package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.DeliveryStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import java.time.Instant;
import java.util.UUID;

public record DeliveryResponse(
        UUID id,
        UUID recipientUserId,
        NotificationChannel channel,
        String maskedDestination,
        DeliveryStatus status,
        int attemptCount,
        int maxAttempts,
        String providerName,
        String providerMessageId,
        Instant nextAttemptAt,
        Instant sentAt,
        Instant deliveredAt,
        Instant readAt,
        String failureCode,
        String failureMessage) {
}
