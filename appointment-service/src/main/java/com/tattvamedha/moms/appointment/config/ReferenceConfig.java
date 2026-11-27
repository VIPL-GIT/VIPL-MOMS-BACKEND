package com.tattvamedha.moms.appointment.config;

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
    ReferenceContributor appointmentReferences() {
        return () -> Map.of(
                "department", List.of(ReferenceContributor.count("doctor_schedules", "department_id"), ReferenceContributor.count("appointments", "department_id")),
                "room", List.of(ReferenceContributor.count("doctor_schedules", "room_id")),
                "healthcare-service", List.of(ReferenceContributor.count("doctor_schedules", "consultation_service_id"), ReferenceContributor.count("appointments", "consultation_service_id")));
    }
}
