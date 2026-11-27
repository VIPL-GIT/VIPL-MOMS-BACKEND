package com.tattvamedha.moms.common.exception;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Maps PostgreSQL constraint / index names to user-friendly messages. Each service declares a bean so that a race
 * that slips past application checks (e.g. two receptionists booking the same slot) still produces a meaningful
 * message instead of a raw SQL error.
 */
public record ConstraintMessageCatalog(Map<String, Message> messages) {

    public record Message(String code, String text) {
    }

    public static ConstraintMessageCatalog of(Map<String, Message> messages) {
        return new ConstraintMessageCatalog(Map.copyOf(messages));
    }

    public static Message msg(String code, String text) {
        return new Message(code, text);
    }

    /** Finds the first catalogued constraint name contained in the database error text. */
    public Optional<Message> resolve(String databaseMessage) {
        if (databaseMessage == null) {
            return Optional.empty();
        }
        String lower = databaseMessage.toLowerCase(Locale.ROOT);
        return messages.entrySet().stream()
                .filter(e -> lower.contains(e.getKey().toLowerCase(Locale.ROOT)))
                .map(Map.Entry::getValue)
                .findFirst();
    }
}
