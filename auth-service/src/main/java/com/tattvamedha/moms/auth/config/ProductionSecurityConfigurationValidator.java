package com.tattvamedha.moms.auth.config;

import com.tattvamedha.moms.auth.exception.SecurityConfigurationException;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Fails fast when the production profile uses development secrets or development OTP logging. */
@Component
@Profile("prod")
public class ProductionSecurityConfigurationValidator {
    private final AuthSecurityProperties properties;
    private final String administrationInternalToken;

    public ProductionSecurityConfigurationValidator(
            AuthSecurityProperties properties,
            @Value("${moms.services.administration.internal-token:}")
            String administrationInternalToken) {
        this.properties = properties;
        this.administrationInternalToken = administrationInternalToken == null
                ? ""
                : administrationInternalToken.trim();
    }

    @PostConstruct
    void validate() {
        if (blank(properties.getJwtSecret())
                || properties.getJwtSecret().startsWith("MOMS-Development")) {
            throw new SecurityConfigurationException("A strong MOMS_JWT_SECRET is required in prod");
        }
        if (blank(properties.getHashPepper())
                || properties.getHashPepper().startsWith("change-this-development")) {
            throw new SecurityConfigurationException("A strong MOMS_HASH_PEPPER is required in prod");
        }
        if (properties.isOtpDevLogCode()) {
            throw new SecurityConfigurationException("MOMS_OTP_DEV_LOG_CODE must be false in prod");
        }
        if (blank(administrationInternalToken)
                || administrationInternalToken.startsWith(
                        "MOMS-Administration-Development")) {
            throw new SecurityConfigurationException(
                    "A strong AUTH_ADMINISTRATION_INTERNAL_TOKEN is required in prod");
        }
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
