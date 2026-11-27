package com.tattvamedha.moms.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class MissingPrimitivesAutoConfigurationTest {

    record Body(String reason, boolean logoutOtherDevices, int count) { }

    @Test
    void leftOutYesNoAndNumberFieldsReadAsDefaults() {
        JsonMapper.Builder builder = JsonMapper.builder();
        new MissingPrimitivesAutoConfiguration().momsMissingPrimitivesAsDefaults().customize(builder);
        Body body = builder.build().readValue("{\"reason\":\"x\"}", Body.class);
        assertThat(body.logoutOtherDevices()).isFalse();
        assertThat(body.count()).isZero();
    }

    @Test
    void withoutTheCustomizerJackson3RefusesTheSameBody() {
        assertThatThrownBy(() -> JsonMapper.builder().build().readValue("{\"reason\":\"x\"}", Body.class))
                .isInstanceOf(tools.jackson.core.JacksonException.class);
    }
}
