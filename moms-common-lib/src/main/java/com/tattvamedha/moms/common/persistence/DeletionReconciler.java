package com.tattvamedha.moms.common.persistence;

import com.tattvamedha.moms.common.reference.ReferenceChecker;
import com.tattvamedha.moms.common.reference.ReferenceCounter;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

/**
 * After a permanent delete, re-asks every service that could hold a reference on a back-off schedule
 * (2 min, 10 min, 1 h, 6 h, 24 h). The deletion itself is guarded by an inactive quiet period, creation-time
 * "active record" validation, a transaction timeout shorter than the quiet period and pending-outbox checks;
 * this is the safety net for anything those miss (a consumer that was down for hours, a manual SQL fix).
 *
 * <p>A late reference is logged at ERROR with the service and record, and stored on the tombstone so operations
 * can repair it. Nothing is deleted or rewritten automatically: the dependent record is clinical or financial
 * history and needs a human decision. Runs safely on several instances ({@code FOR UPDATE SKIP LOCKED}).
 */
public class DeletionReconciler {

    private static final Logger log = LoggerFactory.getLogger(DeletionReconciler.class);

    public static final List<Duration> SCHEDULE = List.of(Duration.ofMinutes(2), Duration.ofMinutes(10),
            Duration.ofHours(1), Duration.ofHours(6), Duration.ofHours(24));
    private static final int BATCH = 10;

    private final JdbcTemplate jdbc;
    private final ReferenceCounter checker;

    public DeletionReconciler(JdbcTemplate jdbc, ReferenceCounter checker) {
        this.jdbc = jdbc;
        this.checker = checker;
    }

    record Due(UUID id, String type, UUID entityId, UUID tenantId, UUID hospitalId, String holders, int checksDone) {
    }

    @Scheduled(fixedDelayString = "${moms.platform.deletion.reconcile-interval:PT1M}",
            initialDelayString = "${moms.platform.deletion.reconcile-initial-delay:PT1M}")
    @Transactional
    public void reconcileDue() {
        reconcile(Instant.now());
    }

    /** Checks every tombstone due at {@code now}; returns how many late references were found. */
    @Transactional
    public int reconcile(Instant now) {
        List<Due> due = jdbc.query("""
                SELECT id, entity_type, entity_id, tenant_id, hospital_id, holders, checks_done
                FROM deletion_tombstones
                WHERE reconciled_at IS NULL AND next_check_at <= ?
                ORDER BY next_check_at
                LIMIT ? FOR UPDATE SKIP LOCKED""",
                (rs, i) -> new Due(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                        rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6), rs.getInt(7)),
                Timestamp.from(now), BATCH);
        int late = 0;
        for (Due tombstone : due) {
            late += check(tombstone, now);
        }
        return late;
    }

    private int check(Due t, Instant now) {
        List<String> found = new ArrayList<>();
        for (ReferenceChecker.Remote remote : decode(t.holders())) {
            try {
                long n = checker.count(remote, t.entityId(), t.tenantId(), t.hospitalId());
                if (n > 0) {
                    found.add(remote.service() + ":" + n);
                }
            } catch (RuntimeException unavailable) {
                // The service could not answer: try the same step again later rather than skipping it.
                log.warn("Deletion reconcile postponed type={} id={} service={}", t.type(), t.entityId(), remote.service());
                jdbc.update("UPDATE deletion_tombstones SET next_check_at = ? WHERE id = ?",
                        Timestamp.from(now.plus(SCHEDULE.get(0))), t.id());
                return 0;
            }
        }
        if (!found.isEmpty()) {
            log.error("Late reference to a permanently deleted record type={} id={} holders={} — repair required",
                    t.type(), t.entityId(), found);
            jdbc.update("UPDATE deletion_tombstones SET late_references = ?, reconciled_at = ?, checks_done = checks_done + 1 WHERE id = ?",
                    String.join(",", found), Timestamp.from(now), t.id());
            return 1;
        }
        int done = t.checksDone() + 1;
        if (done >= SCHEDULE.size()) {
            log.info("Deletion reconciled with no late references type={} id={}", t.type(), t.entityId());
            jdbc.update("UPDATE deletion_tombstones SET checks_done = ?, reconciled_at = ? WHERE id = ?",
                    done, Timestamp.from(now), t.id());
        } else {
            jdbc.update("UPDATE deletion_tombstones SET checks_done = ?, next_check_at = ? WHERE id = ?",
                    done, Timestamp.from(now.plus(SCHEDULE.get(done))), t.id());
        }
        return 0;
    }

    /**
     * Inserts (or refreshes) the tombstone in the caller's transaction, so a rolled-back delete leaves none.
     * Services that do not use {@link DeletionGuard} (department-service) call this directly.
     */
    public static void recordTombstone(JdbcTemplate jdbc, String label, UUID id, UUID tenantId, UUID hospitalId,
                                       List<ReferenceChecker.Remote> remotes) {
        if (remotes.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO deletion_tombstones (id, entity_type, entity_id, tenant_id, hospital_id, holders, deleted_at,
                    next_check_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (entity_type, entity_id) DO UPDATE SET holders = EXCLUDED.holders,
                    deleted_at = EXCLUDED.deleted_at, next_check_at = EXCLUDED.next_check_at, checks_done = 0,
                    reconciled_at = NULL, late_references = NULL""",
                UUID.randomUUID(), typeOf(label), id, tenantId, hospitalId, encode(remotes), Timestamp.from(now),
                Timestamp.from(now.plus(SCHEDULE.get(0))));
    }

    static String typeOf(String label) {
        return label.trim().toLowerCase(Locale.ROOT).replace(' ', '-');
    }

    /** {@code service|type|usedFor} per holder, separated by newlines; the labels never contain either character. */
    static String encode(List<ReferenceChecker.Remote> remotes) {
        StringBuilder b = new StringBuilder();
        for (ReferenceChecker.Remote r : remotes) {
            if (!b.isEmpty()) {
                b.append('\n');
            }
            b.append(r.service()).append('|').append(r.type()).append('|').append(r.usedFor().replace('|', '/').replace('\n', ' '));
        }
        return b.toString();
    }

    static List<ReferenceChecker.Remote> decode(String holders) {
        List<ReferenceChecker.Remote> out = new ArrayList<>();
        for (String line : holders.split("\n")) {
            String[] p = line.split("\\|", 3);
            if (p.length == 3) {
                out.add(new ReferenceChecker.Remote(p[0], p[1], p[2]));
            }
        }
        return out;
    }
}
