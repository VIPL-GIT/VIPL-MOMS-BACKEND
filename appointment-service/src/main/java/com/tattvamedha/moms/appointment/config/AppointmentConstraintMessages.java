package com.tattvamedha.moms.appointment.config;

import static com.tattvamedha.moms.common.exception.ConstraintMessageCatalog.msg;

import com.tattvamedha.moms.common.exception.ConstraintMessageCatalog;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppointmentConstraintMessages {

    @Bean
    ConstraintMessageCatalog constraintMessageCatalog() {
        return ConstraintMessageCatalog.of(Map.of(
                "uk_appointments_slot_position", msg("APPOINTMENT_SLOT_FULL",
                        "An appointment already exists for this doctor and time slot."),
                "uk_appointments_token", msg("TOKEN_CONFLICT", "Queue token conflict. Please retry check-in."),
                "ck_appointments_cancel_reason", msg("REASON_REQUIRED", "A cancellation reason is required.")));
    }
}
