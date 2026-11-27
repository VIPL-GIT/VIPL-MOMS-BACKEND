package com.tattvamedha.moms.administration.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Fails fast if production staff provisioning uses a development service credential. */
@Component
@Profile("prod")
public class ProductionAuthProvisioningConfigurationValidator {

    private final boolean enabled;
    private final String serviceToken;
    private final String authServiceUrl;

    public ProductionAuthProvisioningConfigurationValidator(
            @Value("${moms.services.auth.enabled:false}") boolean enabled,
            @Value("${moms.services.auth.service-token:}") String serviceToken,
            @Value("${moms.services.auth.base-url:}") String authServiceUrl) {
        this.enabled = enabled;
        this.serviceToken = serviceToken == null ? "" : serviceToken.trim();
        this.authServiceUrl = authServiceUrl == null ? "" : authServiceUrl.trim();
    }

    @PostConstruct
    void validate() {
        if (!enabled) {
            return;
        }
        if (serviceToken.isBlank()
                || serviceToken.startsWith("MOMS-Administration-Development")) {
            throw new IllegalStateException(
                    "A strong AUTH_SERVICE_INTERNAL_TOKEN is required when staff provisioning is enabled in prod");
        }
        if (authServiceUrl.isBlank()) {
            throw new IllegalStateException(
                    "AUTH_SERVICE_URL is required when staff provisioning is enabled in prod");
        }
    }
}
