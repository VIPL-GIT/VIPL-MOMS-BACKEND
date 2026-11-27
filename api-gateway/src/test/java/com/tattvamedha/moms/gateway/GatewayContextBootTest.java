package com.tattvamedha.moms.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.gateway.filter.SessionRevocationFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Guards against startup regressions: the whole gateway context, including the session check filter, must load. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "MOMS_ENVIRONMENT=local"
})
class GatewayContextBootTest {

    @Autowired
    SessionRevocationFilter sessionRevocationFilter;

    @Test
    void contextStartsWithSessionRevocationFilter() {
        assertThat(sessionRevocationFilter).isNotNull();
    }
}
