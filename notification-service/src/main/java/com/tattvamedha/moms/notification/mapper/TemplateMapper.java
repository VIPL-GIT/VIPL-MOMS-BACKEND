package com.tattvamedha.moms.notification.mapper;

import com.tattvamedha.moms.notification.dto.TemplateResponse;
import com.tattvamedha.moms.notification.entity.NotificationTemplate;
import org.springframework.stereotype.Component;

@Component
public class TemplateMapper {
    public TemplateResponse toResponse(NotificationTemplate template) {
        return new TemplateResponse(template.getId(), template.getTenantId(), template.getHospitalId(),
                template.getCode(), template.getNotificationType(), template.getChannel(), template.getLocale(),
                template.getSubjectTemplate(), template.getBodyTemplate(), template.getContentType(),
                template.getProviderTemplateId(), template.isActive(), template.getVersionNumber(),
                template.getCreatedBy(), template.getCreatedAt(), template.getUpdatedAt());
    }
}
