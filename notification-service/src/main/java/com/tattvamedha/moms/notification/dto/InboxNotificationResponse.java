package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.NotificationPriority;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.time.Instant;
import java.util.UUID;

public record InboxNotificationResponse(UUID deliveryId, UUID notificationId, NotificationType type,
        NotificationPriority priority, String subject, String body, boolean read, boolean archived,
        Instant createdAt, Instant readAt, Instant archivedAt, String externalReference) { }
