package com.tattvamedha.moms.laboratory.history;

import com.tattvamedha.moms.common.history.HistoryEventsEndpoint;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import com.tattvamedha.moms.common.security.ScopeResolver;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Timeline events owned by laboratory-service: sample collection and verified (released) results.
 * {@code GET /api/v1/laboratory/internal/history/events} (service token only). Summaries carry no clinical text.
 */
@RestController
@RequestMapping("/api/v1/laboratory/internal/history")
public class LaboratoryHistoryEndpoint extends HistoryEventsEndpoint {

    static final String SERVICE = "laboratory-service";

    static final String UNION = """
            SELECT 'COLLECTED:' || l.id AS event_key, 'SAMPLE_COLLECTED' AS event_type, 'INVESTIGATION' AS category, l.patient_id,
                   l.patient_name AS patient_name, l.hospital_id, l.encounter_id, NULL::uuid AS admission_id, l.collected_by AS actor_id,
                   NULL AS actor_name, 'COLLECTING' AS actor_role, l.collected_at AS occurred_at, l.collected_at AS recorded_at,
                   l.status::text AS status, 'LabOrder' AS entity_type, l.id AS entity_id,
                   'Sample collected for ' || l.service_name || COALESCE(' (' || l.specimen_number || ')', '') AS summary,
                   TRUE AS patient_visible
            FROM lab_orders l WHERE /*SCOPE:l:collected_by*/ AND l.collected_at IS NOT NULL
            UNION ALL
            SELECT 'VERIFIED:' || l.id, 'LAB_RESULT_VERIFIED', 'INVESTIGATION', l.patient_id, l.patient_name, l.hospital_id, l.encounter_id,
                   NULL::uuid, l.verified_by, l.verifier_name, 'VERIFYING', l.verified_at, l.verified_at, l.status::text, 'LabOrder', l.id,
                   l.service_name || ' — result verified and released', TRUE
            FROM lab_orders l WHERE /*SCOPE:l:verified_by*/ AND l.verified_at IS NOT NULL AND l.status = 'VERIFIED'
            UNION ALL
            SELECT 'ORDERED_BY:' || l.id, 'LAB_ORDER_RECEIVED', 'INVESTIGATION', l.patient_id, l.patient_name, l.hospital_id, l.encounter_id,
                   NULL::uuid, l.ordering_doctor_id, l.ordering_doctor_name, 'ORDERING', l.ordered_at, l.created_at, l.status::text, 'LabOrder', l.id,
                   l.service_name || ' ordered', FALSE
            FROM lab_orders l WHERE /*SCOPE:l:ordering_doctor_id:actoronly*/
            """;

    public LaboratoryHistoryEndpoint(NamedParameterJdbcTemplate jdbc, ScopeResolver scopes) {
        super(new HistoryQueryRunner(jdbc, SERVICE), UNION, scopes);
    }
}
