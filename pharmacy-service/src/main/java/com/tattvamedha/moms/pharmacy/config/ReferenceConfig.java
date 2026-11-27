package com.tattvamedha.moms.pharmacy.config;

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
    ReferenceContributor pharmacyReferences() {
        return () -> Map.of(
                "medicine", List.of(ReferenceContributor.count("stock_policies", "medicine_id"), ReferenceContributor.count("medicine_batches", "medicine_id"), ReferenceContributor.count("pharmacy_prescription_items", "medicine_id")));
    }
}
