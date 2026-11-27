package com.tattvamedha.moms.laboratory.config;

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
    ReferenceContributor laboratoryReferences() {
        return () -> Map.of(
                "healthcare-service", List.of(ReferenceContributor.count("lab_test_definitions", "service_id"), ReferenceContributor.count("lab_orders", "service_id")));
    }
}
