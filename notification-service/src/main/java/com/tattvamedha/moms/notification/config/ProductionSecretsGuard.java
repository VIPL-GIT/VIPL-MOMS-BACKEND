package com.tattvamedha.moms.notification.config;

import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Refuses to start outside local/dev/test with missing or placeholder delivery secrets, and warns locally.
 * Secrets come only from the environment (MAIL_PASSWORD, PROVIDER_WEBHOOK_TOKEN), never from committed files.
 */
@Component
public class ProductionSecretsGuard {
    private static final Logger log = LoggerFactory.getLogger(ProductionSecretsGuard.class);
    private static final Set<String> NON_PRODUCTION = Set.of("local", "dev", "development", "test", "ci");

    public ProductionSecretsGuard(
            NotificationProperties properties,
            @Value("${MOMS_ENVIRONMENT:local}") String environment,
            @Value("${spring.mail.username:}") String mailUsername,
            @Value("${spring.mail.password:}") String mailPassword) {
        boolean production = !NON_PRODUCTION.contains(environment.trim().toLowerCase(Locale.ROOT));
        String webhookToken = properties.getProviders().getWebhookToken();
        boolean weakWebhookToken = webhookToken == null || webhookToken.length() < 24
                || webhookToken.toLowerCase(Locale.ROOT).contains("change-me");
        boolean emailEnabled = properties.getProviders().getEmail().isEnabled();
        boolean mailCredentialsMissing = emailEnabled && (mailUsername.isBlank() || mailPassword.isBlank());

        if (production && weakWebhookToken) {
            throw new IllegalStateException("PROVIDER_WEBHOOK_TOKEN must be a random value of at least 24 characters when "
                    + "MOMS_ENVIRONMENT=" + environment + ".");
        }
        if (production && mailCredentialsMissing) {
            throw new IllegalStateException("Email delivery is enabled but MAIL_USERNAME / MAIL_PASSWORD are not set "
                    + "(MOMS_ENVIRONMENT=" + environment + ").");
        }
        if (production && properties.isDevLogCodes()) {
            throw new IllegalStateException("moms.notification.dev-log-codes (NOTIFICATION_DEV_LOG_CODES) writes one-time codes "
                    + "to the log and is only allowed when MOMS_ENVIRONMENT is local, dev or test (now " + environment + ").");
        }
        if (properties.isDevLogCodes()) {
            log.warn("LOCAL DEVELOPMENT: one-time codes are written to this log (moms.notification.dev-log-codes=true). "
                    + "Switch it off in application-local.yml when you no longer need it.");
        }
        if (mailCredentialsMissing) {
            log.warn("Email delivery is enabled but MAIL_USERNAME / MAIL_PASSWORD are not set: emails will fail. "
                    + "Set them in the run configuration or environment.");
        }
        if (weakWebhookToken) {
            log.warn("PROVIDER_WEBHOOK_TOKEN is a placeholder; set a random value before production.");
        }
    }
}
