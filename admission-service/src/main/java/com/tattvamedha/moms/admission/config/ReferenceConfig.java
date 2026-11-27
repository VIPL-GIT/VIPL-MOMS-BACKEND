package com.tattvamedha.moms.admission.config;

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
    ReferenceContributor admissionReferences() {
        return () -> Map.of(
                "department", List.of(ReferenceContributor.count("wards", "department_id"), ReferenceContributor.count("admissions", "department_id")),
                "healthcare-service", List.of(ReferenceContributor.count("wards", "bed_charge_service_id")));
    }
}
