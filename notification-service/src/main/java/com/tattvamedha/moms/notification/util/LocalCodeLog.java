package com.tattvamedha.moms.notification.util;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import com.tattvamedha.moms.notification.entity.NotificationDelivery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * LOCAL DEVELOPMENT ONLY. With moms.notification.dev-log-codes=true (env NOTIFICATION_DEV_LOG_CODES), the one-time code of
 * every code message (sign-in, registration, password reset, contact verification, patient record linking) is written to
 * this service's log just before it is handed to the email/SMS provider, so SMS-based flows can be tested without an SMS
 * gateway. The destination is masked. ProductionSecretsGuard refuses to start with this switched on outside local/dev/test.
 */
@Component
public class LocalCodeLog {
    private static final Logger log = LoggerFactory.getLogger(LocalCodeLog.class);
    private final NotificationProperties properties;
    private final RecipientNormalizer normalizer;

    public LocalCodeLog(NotificationProperties properties, RecipientNormalizer normalizer) {
        this.properties = properties;
        this.normalizer = normalizer;
    }

    /** Returns the line it logged (for tests), or null when nothing was logged. */
    public String record(NotificationDelivery delivery) {
        if (!properties.isDevLogCodes() || delivery == null || !SensitivePayloadPolicy.isSensitive(delivery)) return null;
        Object code = delivery.getVariables().get("otp");
        if (code == null) return null;
        String line = String.format("LOCAL DEVELOPMENT CODE type=%s channel=%s to=%s code=%s",
                delivery.getNotification() == null ? "?" : delivery.getNotification().getNotificationType(),
                delivery.getChannel(), normalizer.mask(delivery.getChannel(), delivery.getNormalizedDestination()), code);
        log.warn(line);
        return line;
    }
}
