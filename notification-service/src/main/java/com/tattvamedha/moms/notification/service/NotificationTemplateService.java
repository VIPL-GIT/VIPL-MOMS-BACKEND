package com.tattvamedha.moms.notification.service;

import com.tattvamedha.moms.notification.dto.CreateTemplateRequest;
import com.tattvamedha.moms.notification.dto.TemplateResponse;
import com.tattvamedha.moms.notification.dto.UpdateTemplateRequest;
import com.tattvamedha.moms.notification.entity.NotificationTemplate;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.util.List;
import java.util.UUID;

public interface NotificationTemplateService {
    TemplateResponse create(CreateTemplateRequest request);
    TemplateResponse update(UUID id, UpdateTemplateRequest request);
    TemplateResponse get(UUID id);
    com.tattvamedha.moms.common.api.PageResponse<TemplateResponse> list(String code, NotificationType type, NotificationChannel channel, int page, int size);
    TemplateResponse activate(UUID id);
    TemplateResponse deactivate(UUID id);
    NotificationTemplate resolve(String code, NotificationType type, NotificationChannel channel,
                                 String locale, UUID tenantId, UUID hospitalId);
    /** Permanently deletes an inactive template version that was never used to send anything. */
    void delete(UUID id);
}
