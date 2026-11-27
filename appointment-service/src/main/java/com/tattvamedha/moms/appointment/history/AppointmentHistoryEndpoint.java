package com.tattvamedha.moms.appointment.history;

import com.tattvamedha.moms.common.history.HistoryEventsEndpoint;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import com.tattvamedha.moms.common.security.ScopeResolver;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Timeline events owned by appointment-service: bookings, check-ins, cancellations and no-shows.
 * {@code GET /api/v1/appointments/internal/history/events} (service token only). Summaries carry no clinical text.
 */
@RestController
@RequestMapping("/api/v1/appointments/internal/history")
public class AppointmentHistoryEndpoint extends HistoryEventsEndpoint {

    static final String SERVICE = "appointment-service";

    static final String UNION = """
            SELECT 'BOOKED:' || a.id AS event_key, 'APPOINTMENT_BOOKED' AS event_type, 'APPOINTMENT' AS category, a.patient_id,
                   a.patient_name AS patient_name, a.hospital_id, a.encounter_id, NULL::uuid AS admission_id, a.doctor_id AS actor_id,
                   a.doctor_name AS actor_name, 'CONSULTANT' AS actor_role, a.created_at AS occurred_at, a.created_at AS recorded_at,
                   a.status::text AS status, 'Appointment' AS entity_type, a.id AS entity_id,
                   'Appointment ' || a.appointment_number || ' booked with ' || a.doctor_name || ' for '
                     || to_char(a.appointment_date, 'DD Mon YYYY') || ' ' || to_char(a.start_time, 'HH24:MI') AS summary,
                   TRUE AS patient_visible
            FROM appointments a WHERE /*SCOPE:a:doctor_id*/
            UNION ALL
            SELECT 'CHECKED_IN:' || a.id, 'APPOINTMENT_CHECKED_IN', 'APPOINTMENT', a.patient_id, a.patient_name, a.hospital_id, a.encounter_id,
                   NULL::uuid, a.doctor_id, a.doctor_name, 'CONSULTANT', a.checked_in_at, a.checked_in_at, a.status::text, 'Appointment', a.id,
                   'Checked in for ' || a.doctor_name || COALESCE(' (token ' || a.token_number || ')', ''), TRUE
            FROM appointments a WHERE /*SCOPE:a:doctor_id*/ AND a.checked_in_at IS NOT NULL
            UNION ALL
            SELECT 'CANCELLED:' || a.id, 'APPOINTMENT_CANCELLED', 'APPOINTMENT', a.patient_id, a.patient_name, a.hospital_id, a.encounter_id,
                   NULL::uuid, a.doctor_id, a.doctor_name, 'CONSULTANT', a.cancelled_at, a.cancelled_at, a.status::text, 'Appointment', a.id,
                   'Appointment ' || a.appointment_number || ' cancelled', TRUE
            FROM appointments a WHERE /*SCOPE:a:doctor_id*/ AND a.cancelled_at IS NOT NULL
            UNION ALL
            SELECT 'NO_SHOW:' || a.id, 'APPOINTMENT_NO_SHOW', 'APPOINTMENT', a.patient_id, a.patient_name, a.hospital_id, a.encounter_id,
                   NULL::uuid, a.doctor_id, a.doctor_name, 'CONSULTANT',
                   (a.appointment_date + a.start_time) AT TIME ZONE 'Asia/Kolkata', a.updated_at, a.status::text, 'Appointment', a.id,
                   'Did not attend appointment ' || a.appointment_number, TRUE
            FROM appointments a WHERE /*SCOPE:a:doctor_id*/ AND a.status = 'NO_SHOW'
            """;

    public AppointmentHistoryEndpoint(NamedParameterJdbcTemplate jdbc, ScopeResolver scopes) {
        super(new HistoryQueryRunner(jdbc, SERVICE), UNION, scopes);
    }
}
