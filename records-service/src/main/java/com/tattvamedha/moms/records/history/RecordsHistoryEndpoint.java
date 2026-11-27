package com.tattvamedha.moms.records.history;

import com.tattvamedha.moms.common.history.HistoryEventsEndpoint;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import com.tattvamedha.moms.common.security.ScopeResolver;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Timeline events owned by records-service: clinical documents and allergies.
 * {@code GET /api/v1/records/internal/history/events} (service token only). Summaries carry no clinical text.
 */
@RestController
@RequestMapping("/api/v1/records/internal/history")
public class RecordsHistoryEndpoint extends HistoryEventsEndpoint {

    static final String SERVICE = "records-service";

    static final String UNION = """
            SELECT 'DOCUMENT:' || d.id AS event_key,
                   CASE WHEN d.status = 'ENTERED_IN_ERROR' THEN 'DOCUMENT_ENTERED_IN_ERROR' ELSE 'DOCUMENT_ADDED' END AS event_type,
                   'DOCUMENT' AS category, d.patient_id, NULL AS patient_name, d.hospital_id, d.encounter_id, NULL::uuid AS admission_id,
                   d.created_by AS actor_id, NULL AS actor_name, 'AUTHOR' AS actor_role,
                   COALESCE(d.document_date::timestamp AT TIME ZONE 'Asia/Kolkata', d.created_at) AS occurred_at, d.created_at AS recorded_at,
                   d.status::text AS status, 'ClinicalDocument' AS entity_type, d.id AS entity_id,
                   initcap(lower(replace(d.document_type, '_', ' '))) || ': ' || d.title
                     || CASE WHEN d.version_number > 1 THEN ' (version ' || d.version_number || ')' ELSE '' END AS summary,
                   (NOT d.confidential AND d.status = 'ACTIVE') AS patient_visible
            FROM clinical_documents d WHERE /*SCOPE:d*/
            UNION ALL
            SELECT 'ALLERGY:' || pa.id, CASE WHEN pa.status = 'ENTERED_IN_ERROR' THEN 'ALLERGY_ENTERED_IN_ERROR' ELSE 'ALLERGY_RECORDED' END,
                   'ALLERGY', pa.patient_id, NULL, pa.hospital_id, NULL::uuid, NULL::uuid, NULL::uuid, NULL, NULL, pa.created_at, pa.created_at,
                   pa.status::text, 'PatientAllergy', pa.id,
                   'Allergy recorded: ' || pa.allergen || COALESCE(' (' || lower(pa.severity) || ')', ''), pa.status = 'ACTIVE'
            FROM (SELECT x.*, x.recorded_hospital_id AS hospital_id FROM patient_allergies x) pa WHERE /*SCOPE:pa*/
            """;

    public RecordsHistoryEndpoint(NamedParameterJdbcTemplate jdbc, ScopeResolver scopes) {
        super(new HistoryQueryRunner(jdbc, SERVICE), UNION, scopes);
    }
}
