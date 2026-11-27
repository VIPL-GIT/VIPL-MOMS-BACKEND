package com.tattvamedha.moms.notification.event;

import java.util.List;
import java.util.UUID;

public record NotificationQueuedEvent(UUID notificationId, List<UUID> deliveryIds) {
}
