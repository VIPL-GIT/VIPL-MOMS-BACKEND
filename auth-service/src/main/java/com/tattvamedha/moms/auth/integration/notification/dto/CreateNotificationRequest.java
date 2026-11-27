package com.tattvamedha.moms.auth.integration.notification.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record CreateNotificationRequest(
        String idempotencyKey,
        UUID tenantId,
        UUID hospitalId,
        String externalReference,
        String type,
        String priority,
        String templateCode,
        String locale,
        Instant scheduledAt,
        Map<String, Object> commonVariables,
        Map<String, Object> metadata,
        boolean bypassPreferences,
        List<NotificationRecipientRequest> recipients) {
}
