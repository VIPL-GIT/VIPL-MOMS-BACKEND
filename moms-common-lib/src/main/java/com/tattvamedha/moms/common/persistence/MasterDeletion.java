package com.tattvamedha.moms.common.persistence;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.security.Scope;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Conditional permanent deletion of a hospital-scoped master record (test, examination, ward, store ...), with the
 * same rules as the other MOMS deletions: the record must be in this hospital, deactivated and quiet for the
 * configured period, and have no local usage; it is locked while checked; the deletion is audited and reported to
 * the deletion reconciler after commit. Callers run it inside a transaction.
 */
public class MasterDeletion {

    private static final Logger log = LoggerFactory.getLogger(MasterDeletion.class);
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z_]{1,63}");

    /** A usage check: {@code existsSql} takes the record id as its only parameter and returns a boolean. */
    public record Usage(String existsSql, String code, String message) {
    }

    private final JdbcTemplate jdbc;
    private final DeletionGuard guard;
    private final AuditPublisher audit;

    public MasterDeletion(JdbcTemplate jdbc, DeletionGuard guard, AuditPublisher audit) {
        this.jdbc = jdbc;
        this.guard = guard;
        this.audit = audit;
    }

    public void delete(Scope scope, String table, String label, String entityType, UUID id, List<Usage> usages) {
        delete(scope, table, label, entityType, id, usages, null);
    }

    /**
     * As {@link #delete(Scope, String, String, String, UUID, List)}, running {@code beforeDelete} after every check
     * has passed and immediately before the row is deleted (for example to remove never-used child rows that
     * belong only to this record). It runs in the caller's transaction, so a failure rolls everything back.
     */
    public void delete(Scope scope, String table, String label, String entityType, UUID id, List<Usage> usages,
                       Runnable beforeDelete) {
        if (!IDENTIFIER.matcher(table).matches()) {
            throw new IllegalArgumentException("Invalid table name");
        }
        log.info("Permanent deletion requested type={} id={}", label, id);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT status, updated_at FROM " + table
                + " WHERE id = ? AND tenant_id = ? AND hospital_id = ? FOR UPDATE", id, scope.tenantId(), scope.hospitalId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException(Character.toUpperCase(label.charAt(0)) + label.substring(1));
        }
        Map<String, Object> row = rows.get(0);
        Object updated = row.get("updated_at");
        guard.requireInactive(label, "ACTIVE".equals(String.valueOf(row.get("status"))),
                updated instanceof Timestamp t ? t.toInstant()
                        : updated instanceof java.time.OffsetDateTime o ? o.toInstant() : null, id);
        for (Usage u : usages) {
            guard.blockIf(Boolean.TRUE.equals(jdbc.queryForObject(u.existsSql(), Boolean.class, id)), u.code(), id, u.message());
        }
        if (beforeDelete != null) {
            beforeDelete.run();
        }
        jdbc.update("DELETE FROM " + table + " WHERE id = ?", id);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditPublisher.AuditCategory.DATA_CHANGE,
                entityType.replaceAll("([a-z])([A-Z])", "$1_$2").toUpperCase() + "_DELETED", entityType, id, null,
                "Permanently deleted");
        guard.afterCommit(label, id, () -> "tenantId=" + scope.tenantId() + " hospitalId=" + scope.hospitalId());
    }
}
