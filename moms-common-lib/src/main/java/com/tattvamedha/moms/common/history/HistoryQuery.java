package com.tattvamedha.moms.common.history;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * What a source service is asked for. {@code patientIds} usually holds one patient plus any records merged into it;
 * {@code hospitalIds} are the hospitals the caller was authorised for (never empty). For a clinician's activity
 * ({@code actorId} set) the patient list is empty.
 */
public record HistoryQuery(
        UUID tenantId,
        List<UUID> patientIds,
        List<UUID> hospitalIds,
        UUID actorId,
        HistoryCursor after,
        Instant from,
        Instant to,
        Set<String> categories,
        UUID encounterId,
        boolean patientAudience,
        int limit,
        /* Phase 25: events of one admission (all its encounters, orders, rounds, consultations). */
        UUID admissionId) {

    public static final int MAX_LIMIT = 100;

    public HistoryQuery(UUID tenantId, List<UUID> patientIds, List<UUID> hospitalIds, UUID actorId, HistoryCursor after, Instant from,
                        Instant to, Set<String> categories, UUID encounterId, boolean patientAudience, int limit) {
        this(tenantId, patientIds, hospitalIds, actorId, after, from, to, categories, encounterId, patientAudience, limit, null);
    }

    public HistoryQuery {
        patientIds = patientIds == null ? List.of() : List.copyOf(patientIds);
        hospitalIds = hospitalIds == null ? List.of() : List.copyOf(hospitalIds);
        categories = categories == null ? Set.of() : Set.copyOf(categories);
        limit = Math.max(1, Math.min(limit <= 0 ? 20 : limit, MAX_LIMIT));
    }
}
