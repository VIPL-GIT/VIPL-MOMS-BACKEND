package com.tattvamedha.moms.radiology.history;

import com.tattvamedha.moms.common.history.HistoryEventsEndpoint;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import com.tattvamedha.moms.common.security.ScopeResolver;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Timeline events owned by radiology-service: studies performed and verified (released) reports.
 * {@code GET /api/v1/radiology/internal/history/events} (service token only). Summaries carry no clinical text.
 */
@RestController
@RequestMapping("/api/v1/radiology/internal/history")
public class RadiologyHistoryEndpoint extends HistoryEventsEndpoint {

    static final String SERVICE = "radiology-service";

    static final String UNION = """
            SELECT 'PERFORMED:' || r.id AS event_key, 'IMAGING_PERFORMED' AS event_type, 'INVESTIGATION' AS category, r.patient_id,
                   r.patient_name AS patient_name, r.hospital_id, r.encounter_id, NULL::uuid AS admission_id, r.performed_by AS actor_id,
                   NULL AS actor_name, 'PERFORMING' AS actor_role, r.performed_at AS occurred_at, r.performed_at AS recorded_at,
                   r.status::text AS status, 'ImagingOrder' AS entity_type, r.id AS entity_id,
                   r.service_name || ' performed' || COALESCE(' (' || r.accession_number || ')', '') AS summary, TRUE AS patient_visible
            FROM imaging_orders r WHERE /*SCOPE:r:performed_by*/ AND r.performed_at IS NOT NULL
            UNION ALL
            SELECT 'VERIFIED:' || r.id, 'IMAGING_REPORT_VERIFIED', 'INVESTIGATION', r.patient_id, r.patient_name, r.hospital_id, r.encounter_id,
                   NULL::uuid, r.verified_by, r.verifier_name, 'VERIFYING', r.verified_at, r.verified_at, r.status::text, 'ImagingOrder', r.id,
                   r.service_name || ' — report verified and released', TRUE
            FROM imaging_orders r WHERE /*SCOPE:r:verified_by*/ AND r.verified_at IS NOT NULL AND r.status = 'VERIFIED'
            """;

    public RadiologyHistoryEndpoint(NamedParameterJdbcTemplate jdbc, ScopeResolver scopes) {
        super(new HistoryQueryRunner(jdbc, SERVICE), UNION, scopes);
    }
}
