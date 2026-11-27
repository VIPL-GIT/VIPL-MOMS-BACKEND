package com.tattvamedha.moms.auth.integration.notification.dto;

import java.util.Map;
import java.util.UUID;

public record NotificationRecipientRequest(
        UUID userId,
        String channel,
        String destination,
        String locale,
        Map<String, Object> variables,
        Map<String, Object> metadata) {
}
