package com.tattvamedha.moms.consumer.config;

import static com.tattvamedha.moms.common.exception.ConstraintMessageCatalog.msg;

import com.tattvamedha.moms.common.exception.ConstraintMessageCatalog;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Friendly messages for races that slip past application-level checks. */
@Configuration
public class ConsumerConstraintMessages {

    @Bean
    ConstraintMessageCatalog constraintMessageCatalog() {
        return ConstraintMessageCatalog.of(Map.of(
                "uk_patients_abha", msg("PATIENT_ABHA_EXISTS", "A patient with this ABHA number already exists."),
                "uk_patient_registrations_patient", msg("PATIENT_ALREADY_REGISTERED", "This patient is already registered at this hospital."),
                "uk_patients_uhid", msg("DUPLICATE_UHID", "Patient identifier conflict. Please retry."),
                "uk_patient_registrations_mrn", msg("DUPLICATE_MRN", "Medical record number conflict. Please retry.")));
    }
}
