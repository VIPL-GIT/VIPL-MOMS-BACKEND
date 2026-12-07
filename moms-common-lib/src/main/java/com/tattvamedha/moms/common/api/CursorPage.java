package com.tattvamedha.moms.common.api;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * One page of a long list read with a cursor instead of a page number (scale update, 6 Dec 2026). The database
 * continues from the last row seen ("newer than / older than this time and id"), so page 5,000 costs the same as
 * page 1 and no total is counted. {@code nextCursor} is absent on the last page.
 */
public record CursorPage<T>(List<T> content, int size, boolean hasNext, String nextCursor) {

    public static <T> CursorPage<T> of(List<T> rowsPlusOne, int size, java.util.function.Function<T, Position> position) {
        boolean more = rowsPlusOne.size() > size;
        List<T> content = more ? List.copyOf(rowsPlusOne.subList(0, size)) : List.copyOf(rowsPlusOne);
        String next = more && !content.isEmpty() ? position.apply(content.get(content.size() - 1)).encode() : null;
        return new CursorPage<>(content, size, more, next);
    }

    /** The sort keys of the last row: its time and id. Encoded as opaque URL-safe text. */
    public record Position(Instant at, UUID id) {

        public String encode() {
            String raw = at.getEpochSecond() + "." + at.getNano() + "." + id;
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        }

        /** Null for a blank cursor (first page). Invalid text is refused (INVALID_CURSOR). */
        public static Position decode(String cursor) {
            if (cursor == null || cursor.isBlank()) {
                return null;
            }
            try {
                String[] p = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\.", 3);
                return new Position(Instant.ofEpochSecond(Long.parseLong(p[0]), Long.parseLong(p[1])), UUID.fromString(p[2]));
            } catch (RuntimeException ex) {
                throw new com.tattvamedha.moms.common.exception.BusinessRuleException("INVALID_CURSOR",
                        "The list position is not valid. Start again from the first page.");
            }
        }
    }

    /** Page size between 1 and 100. */
    public static int safeSize(int size) {
        return Math.min(Math.max(size, 1), 100);
    }
}
