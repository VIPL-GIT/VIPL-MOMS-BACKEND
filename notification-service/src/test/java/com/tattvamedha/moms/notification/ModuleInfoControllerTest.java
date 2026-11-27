package com.tattvamedha.moms.notification;

import com.tattvamedha.moms.notification.controller.ModuleInfoController;
import com.tattvamedha.moms.notification.dto.ModuleInfoResponse;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ModuleInfoControllerTest {

    @Test
    void exposesModuleIdentityAndAllSupportedChannels() {
        ModuleInfoResponse response = new ModuleInfoController().moduleInfo();

        assertThat(response.service()).isEqualTo("notification-service");
        assertThat(response.channels())
                .containsExactly("EMAIL", "SMS", "WHATSAPP", "IN_APP");
        assertThat(response.layers())
                .contains("controller", "service", "provider", "repository");
    }
}
