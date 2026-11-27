package com.tattvamedha.moms.notification.service.impl;

import com.tattvamedha.moms.notification.entity.NotificationAuditEvent;
import com.tattvamedha.moms.notification.entity.enums.AuditAction;
import com.tattvamedha.moms.notification.repository.NotificationAuditEventRepository;
import com.tattvamedha.moms.notification.service.AuditService;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class AuditServiceImpl implements AuditService {
    private final NotificationAuditEventRepository repository;

    public AuditServiceImpl(NotificationAuditEventRepository repository) {
        this.repository = repository;
    }

    @Override
    public void record(UUID notificationId, UUID deliveryId, AuditAction action, String actor,
                       String correlationId, Map<String, Object> details) {
        NotificationAuditEvent event = new NotificationAuditEvent();
        event.setNotificationId(notificationId);
        event.setDeliveryId(deliveryId);
        event.setAction(action);
        event.setActor(actor == null || actor.isBlank() ? "system" : actor);
        event.setCorrelationId(correlationId);
        event.setDetails(details);
        repository.save(event);
    }
}
