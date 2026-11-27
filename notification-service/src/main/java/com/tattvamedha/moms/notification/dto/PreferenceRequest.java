package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;
import java.util.UUID;

public record PreferenceRequest(
        UUID tenantId,
        UUID hospitalId,
        NotificationType type,
        @NotNull NotificationChannel channel,
        boolean enabled,
        LocalTime quietHoursStart,
        LocalTime quietHoursEnd,
        @NotBlank @Size(max = 60) String timezone) {
}
