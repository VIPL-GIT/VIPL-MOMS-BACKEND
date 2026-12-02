package com.tattvamedha.moms.common.history;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

/**
 * Runs one service's timeline query with keyset paging, in a single SQL statement. Branches are separated by
 * {@code UNION ALL} on a line of its own.
 *
 * <p>The service supplies a {@code UNION ALL} of SELECTs, one per event kind, each returning the columns
 * {@code event_key, event_type, category, patient_id, patient_name, hospital_id, encounter_id, admission_id, actor_id, actor_name,
 * actor_role, occurred_at, recorded_at, status, entity_type, entity_id, summary, patient_visible}. Each SELECT must
 * contain a scope placeholder, written as a block comment holding {@code SCOPE:alias} or {@code SCOPE:alias:actorColumn} (the column may name another alias, {@code r.doctor_id}),
 * where the scope predicate (tenant, hospitals, and patients or the actor column) is substituted, so the predicate
 * reaches the indexed table and not only the outer query. A branch without an actor column is excluded from
 * activity (actor) queries. A placeholder ending in {@code :actoronly} marks a branch that lists another participant
 * of an event (an anaesthetist, a verifier) and is used only for activity queries, so a patient timeline does not
 * show the same event twice. Only bind parameters are used; no request value is concatenated into SQL.
 */
public final class HistoryQueryRunner {

    /** Column names of every branch, in order (branches after the first do not need aliases). */
    static final String COLUMNS = "event_key, event_type, category, patient_id, patient_name, hospital_id, encounter_id, admission_id, actor_id, actor_name, actor_role, occurred_at, recorded_at, status, entity_type, entity_id, summary, patient_visible";

    private final NamedParameterJdbcTemplate jdbc;
    private final String sourceService;

    public HistoryQueryRunner(NamedParameterJdbcTemplate jdbc, String sourceService) {
        this.jdbc = jdbc;
        this.sourceService = sourceService;
    }

    /** Runs {@code union} (see class comment) for {@code q}. */
    public HistoryPage run(String union, HistoryQuery q) {
        MapSqlParameterSource p = new MapSqlParameterSource()
                .addValue("tenantId", q.tenantId())
                .addValue("hospitalIds", q.hospitalIds())
                .addValue("limit", q.limit());
        if (q.hospitalIds().isEmpty() || (q.patientIds().isEmpty() && q.actorId() == null)) {
            return new HistoryPage(List.of(), null, List.of());
        }
        String sql = union;
        if (!q.patientIds().isEmpty()) {
            p.addValue("patientIds", q.patientIds());
        }
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (q.actorId() != null) {
            p.addValue("actorId", q.actorId());
            where.append(" AND ev.actor_id = :actorId");
        }
        if (q.from() != null) {
            p.addValue("from", Timestamp.from(q.from()));
            where.append(" AND ev.occurred_at >= :from");
        }
        if (q.to() != null) {
            p.addValue("to", Timestamp.from(q.to()));
            where.append(" AND ev.occurred_at < :to");
        }
        if (!q.categories().isEmpty()) {
            p.addValue("categories", List.copyOf(q.categories()));
            where.append(" AND ev.category IN (:categories)");
        }
        if (q.encounterId() != null) {
            p.addValue("encounterId", q.encounterId());
            where.append(" AND ev.encounter_id = :encounterId");
        }
        if (q.admissionId() != null) {
            p.addValue("admissionId", q.admissionId());
            where.append(" AND ev.admission_id = :admissionId");
        }
        if (q.patientAudience()) {
            where.append(" AND ev.patient_visible");
        }
        HistoryCursor c = q.after();
        if (c != null) {
            p.addValue("cAt", Timestamp.from(c.occurredAt()));
            int cmp = sourceService.compareTo(c.sourceService());
            if (cmp < 0) {
                where.append(" AND ev.occurred_at <= :cAt");          // same instant, earlier source: still after the cursor
            } else if (cmp > 0) {
                where.append(" AND ev.occurred_at < :cAt");
            } else {
                p.addValue("cKey", c.eventKey());
                where.append(" AND (ev.occurred_at < :cAt OR (ev.occurred_at = :cAt AND ev.event_key < :cKey))");
            }
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("/\\*SCOPE:([a-z_]+)(?::([a-z_.]+))?(:actoronly)?\\*/").matcher(sql);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String alias = m.group(1);
            String predicate = alias + ".tenant_id = :tenantId AND " + alias + ".hospital_id IN (:hospitalIds)";
            if (q.actorId() != null) {
                predicate += m.group(2) == null ? " AND FALSE"
                        : " AND " + (m.group(2).contains(".") ? m.group(2) : alias + "." + m.group(2)) + " = :actorId";
            } else if (m.group(3) != null) {
                predicate += " AND FALSE"; // a second participant of an event already listed for the patient
            } else {
                predicate += " AND " + alias + ".patient_id IN (:patientIds)";
            }
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(predicate));
        }
        m.appendTail(out);
        // Each branch is filtered, ordered and limited on its own, so PostgreSQL can walk the (scope, time) index
        // of every source backwards and stop after :limit rows instead of sorting a clinician's whole history.
        String order = " ORDER BY ev.occurred_at DESC, ev.event_key DESC LIMIT :limit";
        StringBuilder branches = new StringBuilder();
        for (String branch : out.toString().split("(?m)^\\s*UNION ALL\\s*$")) {
            if (branches.length() > 0) {
                branches.append("\nUNION ALL\n");
            }
            branches.append("(SELECT * FROM (").append(branch).append(") ev(").append(COLUMNS).append(')').append(where)
                    .append(order).append(')');
        }
        String full = "SELECT * FROM (" + branches + ") ev" + order;
        List<HistoryEvent> events = jdbc.query(full, p, (rs, i) -> map(rs));
        String next = events.size() < q.limit() ? null : HistoryCursor.of(events.get(events.size() - 1)).encode();
        return new HistoryPage(events, next, List.of());
    }

    private HistoryEvent map(ResultSet rs) throws SQLException {
        String key = rs.getString("event_key");
        Timestamp occurred = rs.getTimestamp("occurred_at");
        Timestamp recorded = rs.getTimestamp("recorded_at");
        return new HistoryEvent(sourceService + ":" + key, key, rs.getString("event_type"), rs.getString("category"),
                rs.getObject("patient_id", UUID.class), rs.getString("patient_name"), rs.getObject("hospital_id", UUID.class),
                rs.getObject("encounter_id", UUID.class), rs.getObject("admission_id", UUID.class),
                rs.getObject("actor_id", UUID.class), rs.getString("actor_name"), rs.getString("actor_role"),
                occurred.toInstant(), recorded == null ? occurred.toInstant() : recorded.toInstant(),
                rs.getString("status"), sourceService, rs.getString("entity_type"), rs.getObject("entity_id", UUID.class),
                rs.getString("summary"), rs.getBoolean("patient_visible"));
    }

    /** Merges per-source pages (each newest first) into one page of {@code limit} events. */
    public static HistoryPage merge(List<HistoryPage> pages, int limit, List<String> unavailable) {
        List<HistoryEvent> all = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (HistoryPage page : pages) {
            for (HistoryEvent e : page.events()) {
                if (seen.add(e.eventId())) {
                    all.add(e);
                }
            }
        }
        all.sort(HistoryCursor::compareNewestFirst);
        boolean more = pages.stream().anyMatch(pg -> pg.nextCursor() != null) || all.size() > limit;
        List<HistoryEvent> page = all.size() > limit ? all.subList(0, limit) : all;
        String next = more && !page.isEmpty() ? HistoryCursor.of(page.get(page.size() - 1)).encode() : null;
        return new HistoryPage(page, next, unavailable);
    }
}
