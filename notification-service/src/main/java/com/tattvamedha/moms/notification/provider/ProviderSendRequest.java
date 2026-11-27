package com.tattvamedha.moms.notification.provider;

import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.TemplateContentType;
import java.util.Map;
import java.util.UUID;

public record ProviderSendRequest(
        UUID deliveryId,
        NotificationChannel channel,
        String destination,
        String subject,
        String body,
        TemplateContentType contentType,
        String providerTemplateId,
        Map<String, Object> variables,
        Map<String, Object> metadata,
        String correlationId,
        UUID recipientUserId,
        UUID tenantId,
        UUID hospitalId,
        UUID notificationId,
        String notificationType,
        String priority) {

    /** Constructor used before push existed (email/SMS/WhatsApp callers and tests). */
    public ProviderSendRequest(UUID deliveryId, NotificationChannel channel, String destination, String subject, String body,
                               TemplateContentType contentType, String providerTemplateId, Map<String, Object> variables,
                               Map<String, Object> metadata, String correlationId) {
        this(deliveryId, channel, destination, subject, body, contentType, providerTemplateId, variables, metadata,
                correlationId, null, null, null, null, null, null);
    }
}
