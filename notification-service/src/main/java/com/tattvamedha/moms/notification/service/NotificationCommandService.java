package com.tattvamedha.moms.notification.service;

import com.tattvamedha.moms.notification.dto.CreateNotificationRequest;
import com.tattvamedha.moms.notification.dto.NotificationResponse;
import com.tattvamedha.moms.notification.dto.OperationResponse;
import java.util.UUID;

public interface NotificationCommandService {
    NotificationResponse create(CreateNotificationRequest request);
    OperationResponse retry(UUID notificationId);
    OperationResponse cancel(UUID notificationId);
}
