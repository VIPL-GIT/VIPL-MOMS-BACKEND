package com.tattvamedha.moms.notification.util;

import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import com.tattvamedha.moms.notification.entity.enums.NotificationType;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * One-time codes must not stay readable in the notification tables once the message has gone to the provider (or can no
 * longer be sent). A delivery is sensitive when its type is a code message (any *_OTP type: sign-in, registration,
 * password reset, contact verification and change, patient record linking) or when it carries an "otp" variable.
 */
@Component
public class SensitivePayloadPolicy {
    public static final String REDACTED = "[REDACTED SENSITIVE NOTIFICATION]";

    public static boolean isSensitive(NotificationType type, Map<String, Object> variables) {
        return (type != null && type.name().endsWith("_OTP")) || (variables != null && variables.containsKey("otp"));
    }

    public static boolean isSensitive(NotificationDelivery delivery) {
        return delivery != null && isSensitive(
                delivery.getNotification() == null ? null : delivery.getNotification().getNotificationType(),
                delivery.getVariables());
    }

    public void redactAfterProviderSubmission(NotificationDelivery delivery) {
        if (isSensitive(delivery)) {
            delivery.setBody(REDACTED);
            delivery.setVariables(Map.of());
        }
    }
}
