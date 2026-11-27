package com.tattvamedha.moms.notification.repository;

import com.tattvamedha.moms.notification.entity.NotificationAuditEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationAuditEventRepository extends JpaRepository<NotificationAuditEvent, UUID> {
    List<NotificationAuditEvent> findByNotificationIdOrderByCreatedAtAsc(UUID notificationId);
}
