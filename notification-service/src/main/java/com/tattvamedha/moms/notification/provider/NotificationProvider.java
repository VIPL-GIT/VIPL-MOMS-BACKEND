package com.tattvamedha.moms.notification.provider;

import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;

public interface NotificationProvider {
    NotificationChannel channel();
    String providerName();
    ProviderSendResult send(ProviderSendRequest request);
}
