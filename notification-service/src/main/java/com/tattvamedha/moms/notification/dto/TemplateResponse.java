package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import com.tattvamedha.moms.notification.entity.enums.TemplateContentType;
import java.time.Instant;
import java.util.UUID;

public record TemplateResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String code,
        NotificationType type,
        NotificationChannel channel,
        String locale,
        String subjectTemplate,
        String bodyTemplate,
        TemplateContentType contentType,
        String providerTemplateId,
        boolean active,
        int versionNumber,
        String createdBy,
        Instant createdAt,
        Instant updatedAt) {
}
