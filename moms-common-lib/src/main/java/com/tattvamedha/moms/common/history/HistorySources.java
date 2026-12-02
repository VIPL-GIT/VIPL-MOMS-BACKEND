package com.tattvamedha.moms.common.history;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Shared request handling for the internal timeline endpoint every clinical service exposes
 * ({@code GET /api/v1/<service>/internal/history/events}, service token only). The caller (the patient history
 * aggregator or the doctor activity view) has already authorised the patient, hospitals and audience.
 */
public final class HistorySources {

    /** Timeline categories (filter values). */
    public static final Set<String> CATEGORIES = Set.of("APPOINTMENT", "CONSULTATION", "DIAGNOSIS", "OBSERVATION",
            "TREATMENT", "PRESCRIPTION", "INVESTIGATION", "PROCEDURE", "REFERRAL", "ADMISSION", "MEDICATION",
            "DOCUMENT", "BILLING", "ALLERGY", "AMENDMENT");

    private HistorySources() {
    }

    public static HistoryQuery query(UUID tenantId, List<UUID> patientIds, List<UUID> hospitalIds, UUID actorId,
                                     String cursor, Instant from, Instant to, String categories, UUID encounterId,
                                     boolean patientAudience, int limit) {
        return query(tenantId, patientIds, hospitalIds, actorId, cursor, from, to, categories, encounterId, patientAudience, limit, null);
    }

    public static HistoryQuery query(UUID tenantId, List<UUID> patientIds, List<UUID> hospitalIds, UUID actorId,
                                     String cursor, Instant from, Instant to, String categories, UUID encounterId,
                                     boolean patientAudience, int limit, UUID admissionId) {
        return new HistoryQuery(tenantId, patientIds, hospitalIds, actorId, HistoryCursor.decode(cursor), from, to,
                categories(categories), encounterId, patientAudience, limit, admissionId);
    }

    /** Comma-separated categories, unknown values ignored (so an older service never fails a newer client). */
    public static Set<String> categories(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(csv.split(",")).map(String::trim).map(String::toUpperCase)
                .filter(CATEGORIES::contains).collect(Collectors.toUnmodifiableSet());
    }
}
