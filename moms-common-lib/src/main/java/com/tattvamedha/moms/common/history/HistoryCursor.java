package com.tattvamedha.moms.common.history;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

/**
 * Keyset position in a timeline ordered by (occurredAt DESC, sourceService DESC, eventKey DESC). Opaque to clients
 * (URL-safe Base64). Stable under inserts: a new event never shifts or repeats the events already returned.
 */
public record HistoryCursor(Instant occurredAt, String sourceService, String eventKey) {

    public static HistoryCursor of(HistoryEvent e) {
        return new HistoryCursor(e.occurredAt(), e.sourceService(), e.eventKey());
    }

    public String encode() {
        long micros = occurredAt.getEpochSecond() * 1_000_000L + occurredAt.getNano() / 1_000;
        String raw = micros + "|" + sourceService + "|" + eventKey;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    /** null for a blank cursor (first page); 400 INVALID_CURSOR for anything that is not a cursor we issued. */
    public static HistoryCursor decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] p = raw.split("\\|", 3);
            long micros = Long.parseLong(p[0]);
            Instant at = Instant.ofEpochSecond(Math.floorDiv(micros, 1_000_000L), Math.floorMod(micros, 1_000_000L) * 1_000L);
            if (p[1].isBlank() || p[2].isBlank() || p[1].length() > 60 || p[2].length() > 200) {
                throw new IllegalArgumentException();
            }
            return new HistoryCursor(at, p[1], p[2]);
        } catch (RuntimeException e) {
            throw new BusinessRuleException("INVALID_CURSOR", "The history page link is no longer valid. Reload the history.");
        }
    }

    /** Newest-first comparison used to merge pages from several services. */
    public static int compareNewestFirst(HistoryEvent a, HistoryEvent b) {
        int c = b.occurredAt().compareTo(a.occurredAt());
        if (c != 0) {
            return c;
        }
        c = b.sourceService().compareTo(a.sourceService());
        return c != 0 ? c : b.eventKey().compareTo(a.eventKey());
    }
}
