package com.tattvamedha.moms.billing.config;

import com.tattvamedha.moms.common.reference.ReferenceContributor;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Tables in this service that hold IDs owned by other services. Owners call
 * {@code GET /internal/references/{type}/{id}} before permanently deleting such a record.
 */
@Configuration
public class ReferenceConfig {

    @Bean
    ReferenceContributor billingReferences() {
        return () -> Map.of(
                "department", List.of(ReferenceContributor.count("charges", "department_id")),
                "healthcare-service", List.of(ReferenceContributor.count("charges", "service_id")));
    }
}
