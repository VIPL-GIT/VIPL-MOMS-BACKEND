package com.tattvamedha.moms.auth.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AuthSecurityPropertiesMaintenanceTest {
    @Test
    void providesRequestedMaintenanceDefaults() {
        AuthSecurityProperties properties = new AuthSecurityProperties();

        assertThat(properties.getPasswordExpiryDays()).isEqualTo(60);
        assertThat(properties.isMaintenanceEnforcementEnabled()).isTrue();
        assertThat(properties.isPasswordChangeMandatory()).isTrue();
    }
}
