package com.tattvamedha.moms.common.persistence;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceInUseException;
import com.tattvamedha.moms.common.reference.ReferenceChecker;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Shared rules for permanently deleting a master record that was created by mistake and never used.
 * Callers lock the row first ({@code PESSIMISTIC_WRITE}), then apply these checks in the same transaction:
 * <ol>
 *   <li>{@link #requireInactive}: the record must be deactivated, and must have stayed inactive for a short
 *       quiet period, so requests that validated it while it was still active have finished;</li>
 *   <li>{@link #blockIf}: no local child or history rows;</li>
 *   <li>{@link #requireUnusedElsewhere}: no other service references it (fails closed when a service cannot answer).</li>
 * </ol>
 */
public class DeletionGuard {

    private static final Logger log = LoggerFactory.getLogger(DeletionGuard.class);

    private final ReferenceChecker references;
    private final Duration quietPeriod;
    private final JdbcTemplate jdbc;

    public DeletionGuard(ReferenceChecker references, Duration quietPeriod) {
        this(references, quietPeriod, null);
    }

    /** With a {@link JdbcTemplate}, every remote-checked deletion also leaves a tombstone for the reconciler. */
    public DeletionGuard(ReferenceChecker references, Duration quietPeriod, JdbcTemplate jdbc) {
        this.references = references;
        this.quietPeriod = quietPeriod;
        this.jdbc = jdbc;
    }

    public void requireInactive(String label, boolean active, Instant lastChangedAt, UUID id) {
        if (active) {
            log.warn("Permanent deletion blocked: record is active type={} id={}", label, id);
            throw new BusinessRuleException("DEACTIVATE_BEFORE_DELETE", "Deactivate this " + label + " before deleting it permanently.");
        }
        if (lastChangedAt != null && !quietPeriod.isZero() && lastChangedAt.plus(quietPeriod).isAfter(Instant.now())) {
            log.warn("Permanent deletion blocked: changed too recently type={} id={}", label, id);
            throw new BusinessRuleException("RECENTLY_CHANGED",
                    "This " + label + " was changed moments ago. Wait about " + Math.max(1, quietPeriod.toSeconds())
                            + " seconds for any in-progress work to finish, then delete it.");
        }
    }

    public void blockIf(boolean blocked, String code, UUID id, String message) {
        if (blocked) {
            log.warn("Permanent deletion blocked by dependencies code={} id={}", code, id);
            throw new ResourceInUseException(code, message);
        }
    }

    /** Asks each service in turn; the first one still using the record blocks the deletion. */
    public void requireUnusedElsewhere(String label, UUID id, UUID tenantId, UUID hospitalId, List<ReferenceChecker.Remote> remotes) {
        for (ReferenceChecker.Remote remote : remotes) {
            long n = references.count(remote, id, tenantId, hospitalId);
            blockIf(n > 0, label.toUpperCase().replace(' ', '_') + "_IN_USE", id,
                    "This " + label + " cannot be deleted because it is used in " + remote.usedFor()
                            + ". Keep it deactivated instead.");
        }
        tombstone(label, id, tenantId, hospitalId, remotes);
    }

    /**
     * Records the deletion in {@code deletion_tombstones}, in the caller's transaction (a rolled-back delete leaves
     * no tombstone). {@link DeletionReconciler} re-asks the same services for a while afterwards so a reference
     * written by a delayed consumer or an in-flight request is reported instead of silently orphaned.
     */
    public void tombstone(String label, UUID id, UUID tenantId, UUID hospitalId, List<ReferenceChecker.Remote> remotes) {
        if (jdbc == null || remotes.isEmpty()) {
            return;
        }
        DeletionReconciler.recordTombstone(jdbc, label, id, tenantId, hospitalId, remotes);
    }

    /** Logs the deletion only once the transaction has committed. */
    public void afterCommit(String label, UUID id, Supplier<String> detail) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    log.info("Permanently deleted type={} id={} {}", label, id, detail.get());
                }
            });
        }
    }
}
