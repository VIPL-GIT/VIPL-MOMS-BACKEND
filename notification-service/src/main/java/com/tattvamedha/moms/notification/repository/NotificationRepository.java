package com.tattvamedha.moms.notification.repository;

import com.tattvamedha.moms.notification.entity.Notification;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface NotificationRepository extends JpaRepository<Notification, UUID>, JpaSpecificationExecutor<Notification> {
    Optional<Notification> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);
    Optional<Notification> findByTenantIdIsNullAndIdempotencyKey(String idempotencyKey);

    java.util.List<Notification> findByExternalReferenceAndNotificationTypeAndStatusIn(String externalReference,
            com.tattvamedha.moms.notification.entity.enums.NotificationType type,
            java.util.Collection<com.tattvamedha.moms.notification.entity.enums.NotificationStatus> statuses);
}
