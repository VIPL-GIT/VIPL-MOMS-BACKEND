package com.tattvamedha.moms.notification.service;

import com.tattvamedha.moms.notification.dto.*;
import java.util.List;
import java.util.UUID;

public interface NotificationInboxService {
    com.tattvamedha.moms.common.api.PageResponse<InboxNotificationResponse> list(UUID userId,String filter,int page,int size);
    InboxNotificationResponse get(UUID userId, UUID deliveryId);
    InboxCountResponse unreadCount(UUID userId);
    InboxOperationResponse markRead(UUID userId, UUID deliveryId);
    InboxOperationResponse markAllRead(UUID userId);
    InboxOperationResponse archive(UUID userId, UUID deliveryId);
    InboxOperationResponse archiveRead(UUID userId);
}
