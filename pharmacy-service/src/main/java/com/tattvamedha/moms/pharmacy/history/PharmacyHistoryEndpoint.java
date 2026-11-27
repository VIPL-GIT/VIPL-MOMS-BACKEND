package com.tattvamedha.moms.pharmacy.history;

import com.tattvamedha.moms.common.history.HistoryEventsEndpoint;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import com.tattvamedha.moms.common.security.ScopeResolver;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Timeline events owned by pharmacy-service: medicines dispensed and returned.
 * {@code GET /api/v1/pharmacy/internal/history/events} (service token only). Summaries carry no clinical text.
 */
@RestController
@RequestMapping("/api/v1/pharmacy/internal/history")
public class PharmacyHistoryEndpoint extends HistoryEventsEndpoint {

    static final String SERVICE = "pharmacy-service";

    static final String UNION = """
            SELECT 'DISPENSED:' || d.id AS event_key,
                   CASE WHEN d.status = 'COMPLETED' THEN 'MEDICINES_DISPENSED' ELSE 'MEDICINES_RETURNED' END AS event_type,
                   'MEDICATION' AS category, d.patient_id, p.patient_name AS patient_name, d.hospital_id, p.encounter_id,
                   p.admission_id, d.dispensed_by AS actor_id, NULL AS actor_name, 'DISPENSING' AS actor_role,
                   d.dispensed_at AS occurred_at, d.created_at AS recorded_at, d.status::text AS status, 'Dispensation' AS entity_type,
                   d.id AS entity_id,
                   'Medicines dispensed (' || d.dispensation_number || ') for prescription ' || p.prescription_number
                     || CASE WHEN d.status <> 'COMPLETED' THEN ' — ' || lower(replace(d.status, '_', ' ')) ELSE '' END AS summary,
                   TRUE AS patient_visible
            FROM dispensations d JOIN pharmacy_prescriptions p ON p.id = d.prescription_id WHERE /*SCOPE:d:dispensed_by*/
            """;

    public PharmacyHistoryEndpoint(NamedParameterJdbcTemplate jdbc, ScopeResolver scopes) {
        super(new HistoryQueryRunner(jdbc, SERVICE), UNION, scopes);
    }
}
