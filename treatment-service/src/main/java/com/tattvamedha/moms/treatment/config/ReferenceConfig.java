package com.tattvamedha.moms.treatment.config;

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
    ReferenceContributor treatmentReferences() {
        return () -> Map.of(
                "department", List.of(ReferenceContributor.count("encounters", "department_id"), ReferenceContributor.count("referrals", "to_department_id")),
                "medicine", List.of(ReferenceContributor.count("prescription_items", "medicine_id")),
                "healthcare-service", List.of(ReferenceContributor.count("clinical_orders", "service_id")));
    }
}
