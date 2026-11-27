package com.tattvamedha.moms.treatment.config;

import static com.tattvamedha.moms.common.exception.ConstraintMessageCatalog.msg;

import com.tattvamedha.moms.common.exception.ConstraintMessageCatalog;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TreatmentConstraintMessages {

    @Bean
    ConstraintMessageCatalog constraintMessageCatalog() {
        return ConstraintMessageCatalog.of(Map.of(
                "ex_surgery_theatre_overlap", msg("THEATRE_UNAVAILABLE", "The operation theatre is already booked for an overlapping time."),
                "uk_encounters_appointment", msg("ENCOUNTER_EXISTS_FOR_APPOINTMENT", "An encounter is already open for this appointment."),
                "uk_diagnoses_primary", msg("PRIMARY_DIAGNOSIS_EXISTS", "This encounter already has a primary diagnosis."),
                "ck_surgery_safety", msg("SURGERY_NOT_CLEARED", "Consent and the pre-operative checklist must be complete first."),
                "ck_prescription_items_dispensed", msg("OVER_DISPENSE", "Dispensed quantity cannot exceed the prescribed quantity.")));
    }
}
