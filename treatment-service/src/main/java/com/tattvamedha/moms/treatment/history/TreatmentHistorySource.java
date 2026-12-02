package com.tattvamedha.moms.treatment.history;

import com.tattvamedha.moms.common.history.HistoryPage;
import com.tattvamedha.moms.common.history.HistoryQuery;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Timeline events owned by treatment-service: consultations (encounters), diagnoses, vitals, treatment plans,
 * prescriptions, investigation orders, referrals, surgeries and note amendments. Clinical note text, diagnosis
 * notes and results are never put in a summary.
 */
@Component
public class TreatmentHistorySource {

    static final String SERVICE = "treatment-service";

    /** Columns: see {@link HistoryQueryRunner}. */
    static final String UNION = """
            SELECT 'ENCOUNTER:' || e.id AS event_key,
                   CASE WHEN e.status = 'CANCELLED' THEN 'ENCOUNTER_CANCELLED' ELSE 'ENCOUNTER_STARTED' END AS event_type,
                   'CONSULTATION' AS category, e.patient_id, e.patient_name AS patient_name, e.hospital_id, e.id AS encounter_id, e.admission_id,
                   e.doctor_id AS actor_id, e.doctor_name AS actor_name, 'TREATING' AS actor_role,
                   e.started_at AS occurred_at, e.created_at AS recorded_at, e.status::text AS status,
                   'Encounter' AS entity_type, e.id AS entity_id,
                   CASE e.encounter_type WHEN 'OPD' THEN 'OPD' WHEN 'IPD' THEN 'Inpatient' WHEN 'EMERGENCY' THEN 'Emergency'
                        WHEN 'DAYCARE' THEN 'Day-care' ELSE 'Tele' END || ' visit ' || e.encounter_number || ' — ' || e.doctor_name
                     || CASE WHEN e.status = 'CANCELLED' THEN ' (cancelled)' ELSE '' END AS summary,
                   e.status <> 'CANCELLED' AS patient_visible
            FROM encounters e WHERE /*SCOPE:e:doctor_id*/
            UNION ALL
            SELECT 'ENCOUNTER_COMPLETED:' || e.id, 'ENCOUNTER_COMPLETED', 'CONSULTATION', e.patient_id, e.patient_name, e.hospital_id, e.id,
                   e.admission_id, e.doctor_id, e.doctor_name, 'TREATING', e.completed_at, e.updated_at, e.status::text,
                   'Encounter', e.id,
                   'Consultation completed — ' || e.doctor_name
                     || CASE WHEN e.follow_up_date IS NOT NULL THEN '; follow-up on ' || to_char(e.follow_up_date, 'DD Mon YYYY') ELSE '' END,
                   TRUE
            FROM encounters e WHERE /*SCOPE:e:doctor_id*/ AND e.completed_at IS NOT NULL AND e.status = 'COMPLETED'
            UNION ALL
            SELECT 'DIAGNOSIS:' || d.id, CASE WHEN d.status = 'ENTERED_IN_ERROR' THEN 'DIAGNOSIS_ENTERED_IN_ERROR'
                        WHEN d.supersedes_id IS NOT NULL THEN 'DIAGNOSIS_AMENDED' ELSE 'DIAGNOSIS_RECORDED' END,
                   'DIAGNOSIS', d.patient_id, e.patient_name, d.hospital_id, d.encounter_id, e.admission_id, e.doctor_id, e.doctor_name,
                   'TREATING', d.created_at, d.created_at, d.status::text, 'Diagnosis', d.id,
                   initcap(lower(d.diagnosis_type)) || ' diagnosis: ' || d.description
                     || COALESCE(' (' || d.icd10_code || ')', '')
                     || CASE WHEN d.status = 'ENTERED_IN_ERROR' THEN ' — entered in error'
                             WHEN d.status = 'SUPERSEDED' THEN ' — superseded by an amendment'
                             WHEN d.supersedes_id IS NOT NULL THEN ' — amended' ELSE '' END,
                   FALSE
            FROM diagnoses d JOIN encounters e ON e.id = d.encounter_id WHERE /*SCOPE:d*/
            UNION ALL
            SELECT 'VITALS:' || v.id, 'VITALS_RECORDED', 'OBSERVATION', v.patient_id, e.patient_name, v.hospital_id, v.encounter_id, e.admission_id,
                   v.recorded_by, NULL, 'RECORDING', v.recorded_at, v.created_at, 'RECORDED', 'VitalSign', v.id,
                   'Vital signs recorded', FALSE
            FROM vital_signs v JOIN encounters e ON e.id = v.encounter_id WHERE /*SCOPE:v:recorded_by*/
            UNION ALL
            SELECT 'PLAN:' || t.id, 'TREATMENT_PLAN_RECORDED', 'TREATMENT', t.patient_id, e.patient_name, t.hospital_id, t.encounter_id,
                   e.admission_id, e.doctor_id, e.doctor_name, 'TREATING', t.created_at, t.created_at,
                   CASE WHEN t.active THEN 'ACTIVE' ELSE 'ENDED' END, 'TreatmentPlan', t.id,
                   'Treatment plan recorded — ' || e.doctor_name, FALSE
            FROM treatment_plans t JOIN encounters e ON e.id = t.encounter_id WHERE /*SCOPE:t*/
            UNION ALL
            SELECT 'PRESCRIPTION:' || p.id, CASE WHEN p.status = 'CANCELLED' THEN 'PRESCRIPTION_CANCELLED' ELSE 'PRESCRIPTION_ISSUED' END,
                   'PRESCRIPTION', p.patient_id, p.patient_name, p.hospital_id, p.encounter_id, e.admission_id, p.prescriber_id, p.prescriber_name,
                   'PRESCRIBER', p.issued_at, p.created_at, p.status::text, 'Prescription', p.id,
                   'Prescription ' || p.prescription_number || ' — '
                     || (SELECT count(*) FROM prescription_items i WHERE i.prescription_id = p.id) || ' medicine(s), '
                     || p.prescriber_name,
                   p.status <> 'CANCELLED'
            FROM prescriptions p JOIN encounters e ON e.id = p.encounter_id WHERE /*SCOPE:p:prescriber_id*/
            UNION ALL
            SELECT 'ORDER:' || o.id, CASE WHEN o.status = 'CANCELLED' THEN 'ORDER_CANCELLED' ELSE 'INVESTIGATION_ORDERED' END,
                   'INVESTIGATION', o.patient_id, e.patient_name, o.hospital_id, o.encounter_id, e.admission_id, o.ordered_by, NULL, 'ORDERING',
                   o.ordered_at, o.created_at, o.status::text, 'ClinicalOrder', o.id,
                   initcap(lower(replace(o.order_type, '_', ' '))) || ' ordered: ' || o.service_name, o.status <> 'CANCELLED'
            FROM clinical_orders o JOIN encounters e ON e.id = o.encounter_id WHERE /*SCOPE:o:ordered_by*/
            UNION ALL
            SELECT 'REFERRAL:' || r.id, CASE WHEN r.admission_id IS NOT NULL THEN 'CONSULTATION_REQUESTED' ELSE 'REFERRAL_CREATED' END,
                   'REFERRAL', r.patient_id, e.patient_name, r.hospital_id, r.encounter_id, COALESCE(r.admission_id, e.admission_id),
                   COALESCE(r.referring_doctor_id, e.doctor_id), COALESCE(r.referring_doctor_name, e.doctor_name), 'REFERRING',
                   r.created_at, r.created_at, r.status::text, 'Referral', r.id,
                   CASE WHEN r.admission_id IS NOT NULL THEN 'Specialist consultation requested: ' || COALESCE(r.to_department_name, 'specialist')
                             || COALESCE(' (' || r.to_doctor_name || ')', '')
                        WHEN r.referral_type = 'EXTERNAL' THEN 'Referred to ' || COALESCE(r.external_facility, 'another facility')
                        ELSE 'Internal referral' END || ' — ' || COALESCE(r.referring_doctor_name, e.doctor_name), TRUE
            FROM referrals r JOIN encounters e ON e.id = r.encounter_id WHERE /*SCOPE:r*/
            UNION ALL
            SELECT 'CONSULTATION_DONE:' || r.id, 'CONSULTATION_COMPLETED', 'REFERRAL', r.patient_id, r.patient_name, r.hospital_id,
                   r.seen_encounter_id, r.admission_id, r.to_doctor_id, r.to_doctor_name, 'CONSULTANT', r.completed_at, r.completed_at,
                   r.status::text, 'Referral', r.id,
                   'Specialist consultation completed: ' || COALESCE(r.to_department_name, 'specialist') || ' — ' || COALESCE(r.to_doctor_name, ''), TRUE
            FROM referrals r WHERE /*SCOPE:r:to_doctor_id*/ AND r.admission_id IS NOT NULL AND r.status = 'COMPLETED'
            UNION ALL
            SELECT 'PROBLEM:' || p.id, CASE WHEN p.status = 'ACTIVE' THEN 'PROBLEM_ADDED' ELSE 'PROBLEM_' || p.status END,
                   'DIAGNOSIS', p.patient_id, NULL, p.hospital_id, p.encounter_id, p.admission_id, p.recorded_by, p.recorded_by_name,
                   'DIAGNOSING', p.recorded_at, p.created_at, p.status, 'AdmissionProblem', p.id,
                   initcap(lower(p.classification)) || ' problem: ' || p.description || COALESCE(' (' || p.code || ')', '')
                     || CASE WHEN p.status = 'ACTIVE' THEN '' ELSE ' — ' || lower(replace(p.status, '_', ' ')) END, FALSE
            FROM admission_problems p WHERE /*SCOPE:p:recorded_by*/
            UNION ALL
            SELECT 'SURGERY:' || s.id,
                   CASE WHEN s.status = 'COMPLETED' THEN 'SURGERY_COMPLETED' WHEN s.status = 'CANCELLED' THEN 'SURGERY_CANCELLED'
                        ELSE 'SURGERY_SCHEDULED' END,
                   'PROCEDURE', s.patient_id, s.patient_name, s.hospital_id, s.encounter_id, s.admission_id, s.surgeon_id, s.surgeon_name, 'SURGEON',
                   COALESCE(s.actual_end, s.actual_start, s.scheduled_start), s.created_at, s.status::text, 'SurgeryBooking', s.id,
                   COALESCE(s.procedure_name, 'Surgery') || ' — ' || s.surgeon_name, s.status <> 'CANCELLED'
            FROM surgery_bookings s WHERE /*SCOPE:s:surgeon_id*/
            UNION ALL
            SELECT 'SURGERY_ANAESTHESIA:' || s.id, CASE WHEN s.status = 'COMPLETED' THEN 'SURGERY_COMPLETED' ELSE 'SURGERY_SCHEDULED' END,
                   'PROCEDURE', s.patient_id, s.patient_name, s.hospital_id, s.encounter_id, s.admission_id, s.anaesthetist_id, NULL, 'ANAESTHETIST',
                   COALESCE(s.actual_end, s.actual_start, s.scheduled_start), s.created_at, s.status::text, 'SurgeryBooking', s.id,
                   COALESCE(s.procedure_name, 'Surgery') || ' — anaesthesia', FALSE
            FROM surgery_bookings s WHERE /*SCOPE:s:anaesthetist_id:actoronly*/ AND s.status <> 'CANCELLED'
            UNION ALL
            SELECT 'AMENDMENT:' || n.id, 'NOTE_AMENDED', 'AMENDMENT', e.patient_id, e.patient_name, n.hospital_id, n.encounter_id, e.admission_id,
                   NULL::uuid, NULL, 'AMENDING', n.created_at, n.created_at, 'AMENDED', 'EncounterNoteRevision', n.id,
                   'Clinical note amended (' || replace(n.field_name, '_', ' ') || ')', FALSE
            FROM encounter_note_revisions n JOIN encounters e ON e.id = n.encounter_id WHERE /*SCOPE:e*/ AND n.amendment
            """;

    private final HistoryQueryRunner runner;

    public TreatmentHistorySource(NamedParameterJdbcTemplate jdbc) {
        this.runner = new HistoryQueryRunner(jdbc, SERVICE);
    }

    public HistoryPage events(HistoryQuery q) {
        return runner.run(UNION, q);
    }
}
