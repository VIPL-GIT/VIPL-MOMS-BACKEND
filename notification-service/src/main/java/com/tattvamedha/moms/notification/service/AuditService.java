package com.tattvamedha.moms.notification.service;

import com.tattvamedha.moms.notification.entity.enums.AuditAction;
import java.util.Map;
import java.util.UUID;

public interface AuditService {
    void record(UUID notificationId, UUID deliveryId, AuditAction action, String actor,
                String correlationId, Map<String, Object> details);
}
