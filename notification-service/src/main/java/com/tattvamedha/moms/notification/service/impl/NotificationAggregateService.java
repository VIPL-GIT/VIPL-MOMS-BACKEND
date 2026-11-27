package com.tattvamedha.moms.notification.service.impl;

import com.tattvamedha.moms.notification.entity.Notification;
import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import com.tattvamedha.moms.notification.entity.enums.DeliveryStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationStatus;
import com.tattvamedha.moms.notification.repository.NotificationDeliveryRepository;
import com.tattvamedha.moms.notification.repository.NotificationRepository;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationAggregateService {
    private static final EnumSet<DeliveryStatus> SUCCESS = EnumSet.of(DeliveryStatus.SENT, DeliveryStatus.DELIVERED, DeliveryStatus.READ);
    private static final EnumSet<DeliveryStatus> TERMINAL = EnumSet.of(DeliveryStatus.SENT, DeliveryStatus.DELIVERED,
            DeliveryStatus.READ, DeliveryStatus.FAILED, DeliveryStatus.CANCELLED);

    private final NotificationRepository notifications;
    private final NotificationDeliveryRepository deliveries;

    public NotificationAggregateService(NotificationRepository notifications, NotificationDeliveryRepository deliveries) {
        this.notifications = notifications;
        this.deliveries = deliveries;
    }

    @Transactional
    public NotificationStatus recompute(UUID notificationId) {
        Notification notification = notifications.findById(notificationId).orElseThrow();
        if (notification.getStatus() == NotificationStatus.CANCELLED) return NotificationStatus.CANCELLED;
        List<NotificationDelivery> items = deliveries.findByNotificationIdOrderByCreatedAtAsc(notificationId);
        boolean anyProcessing = items.stream().anyMatch(item -> item.getStatus() == DeliveryStatus.PROCESSING);
        boolean allCancelled = !items.isEmpty() && items.stream().allMatch(item -> item.getStatus() == DeliveryStatus.CANCELLED);
        boolean allSuccess = !items.isEmpty() && items.stream().allMatch(item -> SUCCESS.contains(item.getStatus()));
        boolean anySuccess = items.stream().anyMatch(item -> SUCCESS.contains(item.getStatus()));
        boolean anyFailed = items.stream().anyMatch(item -> item.getStatus() == DeliveryStatus.FAILED);
        boolean allTerminal = !items.isEmpty() && items.stream().allMatch(item -> TERMINAL.contains(item.getStatus()));

        NotificationStatus status;
        if (allCancelled) status = NotificationStatus.CANCELLED;
        else if (allSuccess) status = NotificationStatus.SENT;
        else if (anyProcessing) status = NotificationStatus.PROCESSING;
        else if (allTerminal && anySuccess) status = NotificationStatus.PARTIALLY_SENT;
        else if (allTerminal && anyFailed) status = NotificationStatus.FAILED;
        else status = NotificationStatus.QUEUED;
        notification.setStatus(status);
        notifications.save(notification);
        return status;
    }
}
