package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.NotificationPriority;
import com.tattvamedha.moms.notification.entity.enums.NotificationStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.time.Instant;
import java.util.UUID;

public record NotificationSummaryResponse(
        UUID id,
        String idempotencyKey,
        NotificationType type,
        NotificationPriority priority,
        NotificationStatus status,
        UUID tenantId,
        UUID hospitalId,
        String externalReference,
        Instant scheduledAt,
        Instant createdAt) {
}
