package com.tattvamedha.moms.radiology.config;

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
    ReferenceContributor radiologyReferences() {
        return () -> Map.of(
                "healthcare-service", List.of(ReferenceContributor.count("imaging_examinations", "service_id"), ReferenceContributor.count("imaging_orders", "service_id")));
    }
}
