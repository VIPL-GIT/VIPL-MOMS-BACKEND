package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** ABDM activity per hospital (who did what, in which environment, with what outcome). Never holds identifiers. */
@Component
public class AbdmActivityLog {

    private final JdbcTemplate jdbc;

    public AbdmActivityLog(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Entry(UUID id, UUID patientId, String action, String outcome, String environment, String detail,
                        String actorName, Instant occurredAt) {
    }

    public void record(UUID tenantId, UUID hospitalId, UUID patientId, String action, String outcome, String environment, String detail) {
        CurrentActor actor = ActorResolver.currentOptional().orElse(null);
        jdbc.update("""
                INSERT INTO abdm_activity (id, tenant_id, hospital_id, patient_id, action, outcome, environment, detail, actor_id,
                  actor_name, occurred_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp())""",
                UUID.randomUUID(), tenantId, hospitalId, patientId, action, outcome, environment == null ? "NONE" : environment,
                detail == null ? null : detail.length() > 500 ? detail.substring(0, 500) : detail,
                actor == null ? null : actor.userId(), actor == null ? "ABDM gateway" : ActorResolver.currentDisplayName());
    }

    public List<Entry> recent(UUID tenantId, UUID hospitalId, UUID patientId, int limit) {
        return jdbc.query("""
                SELECT id, patient_id, action, outcome, environment, detail, actor_name, occurred_at FROM abdm_activity
                WHERE tenant_id = ? AND hospital_id = ? AND (?::uuid IS NULL OR patient_id = ?::uuid)
                ORDER BY occurred_at DESC LIMIT ?""",
                (rs, i) -> new Entry(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant()),
                tenantId, hospitalId, patientId, patientId, Math.max(1, Math.min(limit, 200)));
    }

    static Timestamp ts(Instant i) {
        return i == null ? null : Timestamp.from(i);
    }
}
