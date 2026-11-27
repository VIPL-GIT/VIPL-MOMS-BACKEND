package com.tattvamedha.moms.notification.dto;

import com.tattvamedha.moms.notification.entity.enums.TemplateContentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateTemplateRequest(
        @Size(max = 500) String subjectTemplate,
        @NotBlank String bodyTemplate,
        @NotNull TemplateContentType contentType,
        @Size(max = 200) String providerTemplateId,
        boolean active) {
}
