package com.tattvamedha.moms.notification.service;

import com.tattvamedha.moms.notification.dto.OperationResponse;
import com.tattvamedha.moms.notification.dto.ProviderStatusWebhookRequest;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;

public interface ProviderWebhookService {
    OperationResponse update(NotificationChannel channel, String provider, String token,
                             ProviderStatusWebhookRequest request);
}
