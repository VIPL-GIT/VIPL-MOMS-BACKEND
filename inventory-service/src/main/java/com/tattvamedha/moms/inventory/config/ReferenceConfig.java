package com.tattvamedha.moms.inventory.config;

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
    ReferenceContributor inventoryReferences() {
        return () -> Map.of(
                "department", List.of(ReferenceContributor.count("inventory_stores", "department_id"), ReferenceContributor.count("stock_movements", "issued_to_department_id"), ReferenceContributor.count("assets", "department_id")));
    }
}
