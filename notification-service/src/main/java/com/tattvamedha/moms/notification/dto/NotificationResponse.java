package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.NotificationPriority;
import com.tattvamedha.moms.notification.entity.enums.NotificationStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        String idempotencyKey,
        UUID tenantId,
        UUID hospitalId,
        String externalReference,
        NotificationType type,
        NotificationPriority priority,
        NotificationStatus status,
        Instant scheduledAt,
        String requestedBy,
        String correlationId,
        Map<String, Object> metadata,
        Instant createdAt,
        Instant updatedAt,
        List<DeliveryResponse> deliveries) {
}
