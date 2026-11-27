package com.tattvamedha.moms.notification.util;

import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class SensitivePayloadPolicy {
    private static final Set<NotificationType> SENSITIVE = Set.of(
            NotificationType.REGISTRATION_OTP,
            NotificationType.LOGIN_OTP,
            NotificationType.FIRST_LOGIN_OTP,
            NotificationType.PASSWORD_RESET_OTP);

    public void redactAfterProviderSubmission(NotificationDelivery delivery) {
        if (delivery != null && delivery.getNotification() != null
                && SENSITIVE.contains(delivery.getNotification().getNotificationType())) {
            delivery.setBody("[REDACTED SENSITIVE NOTIFICATION]");
            delivery.setVariables(Map.of());
        }
    }
}
