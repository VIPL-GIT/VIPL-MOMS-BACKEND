package com.tattvamedha.moms.telemedicine.history;

import com.tattvamedha.moms.common.history.HistoryEventsEndpoint;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import com.tattvamedha.moms.common.security.ScopeResolver;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Timeline events owned by telemedicine-service, for the patient's clinical history and ABDM (Ayushman Bharat Digital
 * Mission) care contexts: completed teleconsultations, and spoke-to-hub referrals with the specialist's advice.
 * {@code GET /api/v1/telemedicine/internal/history/events} (service token only). Summaries carry no clinical text.
 *
 * <p>A referral belongs to the referring facility's record (where the patient is cared for), so its events are
 * reported under {@code from_hospital_id}. {@code TELE_REFERRAL_ADVISED} becomes an ABDM OP-consultation care
 * context there, which the patient can link to their ABHA.
 */
@RestController
@RequestMapping("/api/v1/telemedicine/internal/history")
public class TelemedicineHistoryEndpoint extends HistoryEventsEndpoint {

    static final String SERVICE = "telemedicine-service";

    static final String UNION = """
            SELECT 'SESSION:' || s.id AS event_key, 'TELECONSULTATION_COMPLETED' AS event_type, 'CONSULTATION' AS category,
                   s.patient_id, s.patient_name, s.hospital_id, NULL::uuid AS encounter_id, NULL::uuid AS admission_id,
                   s.doctor_id AS actor_id, s.doctor_name AS actor_name, 'DOCTOR' AS actor_role,
                   COALESCE(s.ended_at, s.updated_at) AS occurred_at, s.updated_at AS recorded_at, s.status::text AS status,
                   'TeleSession' AS entity_type, s.id AS entity_id,
                   CASE WHEN s.mode = 'AUDIO' THEN 'Audio teleconsultation' ELSE 'Video teleconsultation' END
                     || ' with ' || s.doctor_name || ' (' || s.session_number || ')' AS summary,
                   TRUE AS patient_visible
            FROM tele_sessions s
            WHERE s.status = 'ENDED' AND s.appointment_id IS NOT NULL AND /*SCOPE:s:doctor_id*/
            UNION ALL
            SELECT 'REFERRAL:' || r.id, 'TELE_REFERRAL_REQUESTED', 'REFERRAL',
                   r.patient_id, r.patient_name, r.hospital_id, r.spoke_encounter_id, NULL::uuid,
                   r.referred_by_staff_id, r.referred_by_name, 'REFERRING_DOCTOR',
                   r.created_at, r.created_at, r.status::text, 'TeleReferral', r.id,
                   'Teleconsultation referral ' || r.referral_number || ' to ' || r.first_to_hospital_name
                     || ' (' || initcap(replace(lower(r.specialty), '_', ' ')) || ')',
                   TRUE
            FROM (SELECT x.*, x.from_hospital_id AS hospital_id,
                         COALESCE((SELECT f.hospital_name FROM tele_facilities f WHERE f.tenant_id = x.tenant_id
                                   AND f.hospital_id = x.first_to_hospital_id), x.to_hospital_name) AS first_to_hospital_name
                  FROM tele_referrals x) r
            WHERE /*SCOPE:r:referred_by_staff_id*/
            UNION ALL
            SELECT 'ADVICE:' || r.id, 'TELE_REFERRAL_ADVISED', 'REFERRAL',
                   r.patient_id, r.patient_name, r.hospital_id, r.spoke_encounter_id, NULL::uuid,
                   r.assigned_doctor_id, r.assigned_doctor_name, 'SPECIALIST',
                   r.advised_at, r.advised_at, r.status::text, 'TeleReferral', r.id,
                   'Specialist advice (' || initcap(replace(lower(r.specialty), '_', ' ')) || ') from ' || r.assigned_doctor_name
                     || ', ' || r.to_hospital_name || ' — referral ' || r.referral_number,
                   TRUE
            FROM (SELECT x.*, x.from_hospital_id AS hospital_id FROM tele_referrals x) r
            WHERE r.advised_at IS NOT NULL AND /*SCOPE:r:assigned_doctor_id*/
            """;

    public TelemedicineHistoryEndpoint(NamedParameterJdbcTemplate jdbc, ScopeResolver scopes) {
        super(new HistoryQueryRunner(jdbc, SERVICE), UNION, scopes);
    }
}
