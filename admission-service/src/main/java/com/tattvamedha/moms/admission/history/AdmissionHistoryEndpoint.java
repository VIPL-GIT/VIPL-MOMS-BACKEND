package com.tattvamedha.moms.admission.history;

import com.tattvamedha.moms.common.history.HistoryEventsEndpoint;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import com.tattvamedha.moms.common.security.ScopeResolver;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Timeline events owned by admission-service: admissions, bed assignments and transfers, corrections of admission details, doctor rounds, nursing observations, medication administration, discharges and emergency visits.
 * {@code GET /api/v1/admissions/internal/history/events} (service token only). Summaries carry no clinical text.
 */
@RestController
@RequestMapping("/api/v1/admissions/internal/history")
public class AdmissionHistoryEndpoint extends HistoryEventsEndpoint {

    static final String SERVICE = "admission-service";

    static final String UNION = """
            SELECT 'ADMITTED:' || a.id AS event_key, 'ADMITTED' AS event_type, 'ADMISSION' AS category, a.patient_id,
                   a.patient_name AS patient_name, a.hospital_id, a.encounter_id, a.id AS admission_id, a.admitting_doctor_id AS actor_id,
                   a.admitting_doctor_name AS actor_name, 'ADMITTING' AS actor_role, a.admitted_at AS occurred_at, a.created_at AS recorded_at,
                   a.status::text AS status, 'Admission' AS entity_type, a.id AS entity_id,
                   'Admitted (' || a.admission_number || ') to ' || COALESCE(w.name, 'ward') || ' under ' || a.attending_doctor_name
                     || CASE WHEN a.status = 'CANCELLED' THEN ' — cancelled' ELSE '' END AS summary,
                   a.status <> 'CANCELLED' AS patient_visible
            FROM admissions a LEFT JOIN wards w ON w.id = a.ward_id WHERE /*SCOPE:a:admitting_doctor_id*/
            UNION ALL
            SELECT 'BED:' || o.id, CASE WHEN NOT EXISTS (SELECT 1 FROM bed_occupancies o2 WHERE o2.admission_id = o.admission_id AND (o2.occupied_at, o2.id) < (o.occupied_at, o.id))
                        THEN 'BED_ASSIGNED' ELSE 'BED_TRANSFERRED' END, 'ADMISSION',
                   a.patient_id, a.patient_name, a.hospital_id, a.encounter_id, a.id, NULL::uuid, NULL, NULL, o.occupied_at, o.created_at,
                   CASE WHEN o.released_at IS NULL THEN 'OCCUPIED' ELSE 'RELEASED' END, 'BedOccupancy', o.id,
                   CASE WHEN NOT EXISTS (SELECT 1 FROM bed_occupancies o2 WHERE o2.admission_id = o.admission_id AND (o2.occupied_at, o2.id) < (o.occupied_at, o.id))
                        THEN 'Bed assigned: ' ELSE 'Moved to bed: ' END || COALESCE(w.name || ' / ', '')
                     || COALESCE('room ' || b.room_number || ' / ', '') || 'bed ' || b.bed_number, TRUE
            FROM bed_occupancies o JOIN admissions a ON a.id = o.admission_id JOIN ward_beds b ON b.id = o.ward_bed_id
                 LEFT JOIN wards w ON w.id = b.ward_id WHERE /*SCOPE:a*/
            UNION ALL
            SELECT 'ROUND:' || r.id, 'DOCTOR_ROUND', 'CONSULTATION', a.patient_id, a.patient_name, a.hospital_id, a.encounter_id, a.id,
                   r.doctor_id, r.doctor_name, 'ROUNDING', r.round_at, r.created_at, 'RECORDED', 'DoctorRound', r.id,
                   'Doctor round — ' || r.doctor_name
                     || CASE r.round_type WHEN 'ROUTINE' THEN '' ELSE ' (' || lower(replace(r.round_type, '_', ' ')) || ')' END
                     || CASE WHEN r.recorded_on_behalf AND r.confirmed_at IS NULL THEN ' — awaiting the doctor''s confirmation' ELSE '' END, FALSE
            FROM doctor_rounds r JOIN admissions a ON a.id = r.admission_id WHERE /*SCOPE:a:r.doctor_id*/
            UNION ALL
            SELECT 'NURSING:' || n.id, CASE WHEN n.observation_type = 'MEDICATION_ADMINISTRATION' THEN 'MEDICATION_ADMINISTERED' ELSE 'NURSING_OBSERVATION' END,
                   CASE WHEN n.observation_type = 'MEDICATION_ADMINISTRATION' THEN 'MEDICATION' ELSE 'OBSERVATION' END,
                   a.patient_id, a.patient_name, a.hospital_id, a.encounter_id, a.id, n.recorded_by, NULL, 'NURSING', n.observed_at, n.created_at,
                   'RECORDED', 'NursingObservation', n.id,
                   CASE WHEN n.observation_type = 'MEDICATION_ADMINISTRATION' THEN 'Medication administered'
                        ELSE initcap(lower(replace(n.observation_type, '_', ' '))) || ' recorded' END, FALSE
            FROM nursing_observations n JOIN admissions a ON a.id = n.admission_id WHERE /*SCOPE:a:n.recorded_by*/
            UNION ALL
            SELECT 'DISCHARGED:' || a.id, 'DISCHARGED', 'ADMISSION', a.patient_id, a.patient_name, a.hospital_id, a.encounter_id, a.id,
                   a.attending_doctor_id, a.attending_doctor_name, 'DISCHARGING', a.discharged_at, a.updated_at, a.status::text, 'Admission', a.id,
                   'Discharged (' || initcap(lower(COALESCE(a.discharge_type, 'ROUTINE'))) || ')'
                     || COALESCE('; follow-up on ' || to_char(a.follow_up_date, 'DD Mon YYYY'), ''), TRUE
            FROM admissions a WHERE /*SCOPE:a:attending_doctor_id*/ AND a.discharged_at IS NOT NULL
            UNION ALL
            SELECT 'ADMISSION_UPDATED:' || g.change_group, 'ADMISSION_UPDATED', 'ADMISSION', a.patient_id, a.patient_name, a.hospital_id,
                   a.encounter_id, a.id, g.changed_by, g.changed_by_name, 'UPDATING', g.changed_at, g.changed_at, a.status::text,
                   'Admission', a.id, 'Admission details changed: ' || g.fields, FALSE
            FROM (SELECT c.change_group, c.admission_id, (array_agg(c.changed_by))[1] AS changed_by,
                         (array_agg(c.changed_by_name))[1] AS changed_by_name, MIN(c.changed_at) AS changed_at,
                         string_agg(lower(replace(c.field, '_', ' ')), ', ' ORDER BY c.field) AS fields
                  FROM admission_changes c GROUP BY c.change_group, c.admission_id) g
                 JOIN admissions a ON a.id = g.admission_id WHERE /*SCOPE:a*/
            UNION ALL
            SELECT 'EMERGENCY:' || v.id, 'EMERGENCY_VISIT', 'CONSULTATION', v.patient_id, v.patient_name, v.hospital_id, v.encounter_id,
                   v.admission_id, v.assigned_doctor_id, v.assigned_doctor_name, 'TREATING', v.arrival_at, v.created_at, v.status::text,
                   'EmergencyVisit', v.id, 'Emergency visit ' || v.er_number, TRUE
            FROM emergency_visits v WHERE /*SCOPE:v:assigned_doctor_id*/ AND v.patient_id IS NOT NULL
            """;

    public AdmissionHistoryEndpoint(NamedParameterJdbcTemplate jdbc, ScopeResolver scopes) {
        super(new HistoryQueryRunner(jdbc, SERVICE), UNION, scopes);
    }
}
