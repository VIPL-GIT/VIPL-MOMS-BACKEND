package com.tattvamedha.moms.notification.service;

import com.tattvamedha.moms.notification.dto.NotificationResponse;
import com.tattvamedha.moms.notification.dto.NotificationSummaryResponse;
import com.tattvamedha.moms.notification.dto.PageResponse;
import com.tattvamedha.moms.notification.entity.enums.NotificationStatus;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.time.Instant;
import java.util.UUID;

public interface NotificationQueryService {
    NotificationResponse get(UUID id);
    PageResponse<NotificationSummaryResponse> search(UUID tenantId, UUID hospitalId,
                                                     NotificationType type, NotificationStatus status,
                                                     Instant createdFrom, Instant createdTo,
                                                     String externalReference, int page, int size);
}
