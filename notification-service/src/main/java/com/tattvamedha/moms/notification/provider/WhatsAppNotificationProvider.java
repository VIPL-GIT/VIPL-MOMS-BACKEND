package com.tattvamedha.moms.notification.provider;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class WhatsAppNotificationProvider extends AbstractHttpNotificationProvider {
    public WhatsAppNotificationProvider(RestClient.Builder restClientBuilder, NotificationProperties properties) {
        super(restClientBuilder, properties);
    }
    @Override public NotificationChannel channel() { return NotificationChannel.WHATSAPP; }
    @Override protected NotificationProperties.HttpProvider configuration() { return properties().getProviders().getWhatsapp(); }
}
