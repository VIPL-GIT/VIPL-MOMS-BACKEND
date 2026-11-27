package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.NotificationPriority;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record CreateNotificationRequest(
        @NotBlank @Size(max = 150) String idempotencyKey,
        UUID tenantId,
        UUID hospitalId,
        @Size(max = 150) String externalReference,
        @NotNull NotificationType type,
        NotificationPriority priority,
        @Size(max = 100) String templateCode,
        @Size(max = 20) String locale,
        Instant scheduledAt,
        Map<String, Object> commonVariables,
        Map<String, Object> metadata,
        boolean bypassPreferences,
        @jakarta.validation.constraints.NotNull @Size(max = 100) List<@Valid RecipientRequest> recipients) {
}
