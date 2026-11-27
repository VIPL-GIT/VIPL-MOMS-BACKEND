package com.tattvamedha.moms.notification.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Prevents false delivery success: mock providers record deliveries as SENT without contacting anyone, so they are
 * refused outright in production and loudly flagged elsewhere.
 */
@Component
public class MockProviderGuard {

    private static final Logger log = LoggerFactory.getLogger(MockProviderGuard.class);

    private final NotificationProperties properties;
    private final String environment;

    public MockProviderGuard(NotificationProperties properties, @Value("${MOMS_ENVIRONMENT:local}") String environment) {
        this.properties = properties;
        this.environment = environment;
        if (properties.isMockEnabled() && "production".equalsIgnoreCase(environment)) {
            throw new IllegalStateException(
                    "NOTIFICATION_MOCK_ENABLED=true is not allowed when MOMS_ENVIRONMENT=production: "
                            + "messages would be reported as sent without being delivered.");
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    void warn() {
        if (properties.isMockEnabled()) {
            log.warn("NOTIFICATION MOCK MODE IS ON (environment={}): deliveries to disabled providers are simulated "
                    + "and recorded with provider 'mock-<channel>'. Nothing reaches real recipients.", environment);
        }
    }
}
