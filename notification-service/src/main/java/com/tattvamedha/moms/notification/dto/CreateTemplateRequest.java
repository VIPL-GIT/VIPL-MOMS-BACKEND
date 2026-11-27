package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import com.tattvamedha.moms.notification.entity.enums.TemplateContentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateTemplateRequest(
        UUID tenantId,
        UUID hospitalId,
        @NotBlank @Size(max = 100) String code,
        @NotNull NotificationType type,
        @NotNull NotificationChannel channel,
        @NotBlank @Size(max = 20) String locale,
        @Size(max = 500) String subjectTemplate,
        @NotBlank String bodyTemplate,
        @NotNull TemplateContentType contentType,
        @Size(max = 200) String providerTemplateId,
        boolean active) {
}
