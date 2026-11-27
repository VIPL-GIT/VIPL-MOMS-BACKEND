package com.tattvamedha.moms.treatment.history;

import com.tattvamedha.moms.common.history.HistoryEventsEndpoint;
import com.tattvamedha.moms.common.history.HistoryQueryRunner;
import com.tattvamedha.moms.common.security.ScopeResolver;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/v1/treatments/internal/history/events} (service token only). */
@RestController
@RequestMapping("/api/v1/treatments/internal/history")
public class TreatmentHistoryEventsEndpoint extends HistoryEventsEndpoint {

    public TreatmentHistoryEventsEndpoint(NamedParameterJdbcTemplate jdbc, ScopeResolver scopes) {
        super(new HistoryQueryRunner(jdbc, TreatmentHistorySource.SERVICE), TreatmentHistorySource.UNION, scopes);
    }
}
