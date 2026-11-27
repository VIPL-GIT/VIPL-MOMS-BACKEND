package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

public record PreferenceResponse(
        UUID id,
        UUID userId,
        UUID tenantId,
        UUID hospitalId,
        NotificationType type,
        NotificationChannel channel,
        boolean enabled,
        LocalTime quietHoursStart,
        LocalTime quietHoursEnd,
        String timezone,
        Instant updatedAt) {
}
