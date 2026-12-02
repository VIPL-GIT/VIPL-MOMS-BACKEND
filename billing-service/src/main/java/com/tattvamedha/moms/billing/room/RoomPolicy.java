package com.tattvamedha.moms.billing.room;

import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The room-charge rules of one admission. Snapshot of the hospital policy taken when the admission's room charges
 * are first computed, so a later policy change never re-prices days of a running admission.
 *
 * @param mode          CALENDAR_DAY (one charge per calendar day; the discharge day only after the checkout cutoff)
 *                      or TWENTY_FOUR_HOUR (one charge per 24 hours from admission; the last part after the grace)
 * @param checkoutCutoff calendar mode: leaving at or before this time is not charged for the discharge day
 * @param graceMinutes  24-hour mode: a last part shorter than this is not charged
 * @param partialRule   FULL (any chargeable part is a full day) or HALF (a part up to {@code halfDayHours} is half)
 * @param halfDayHours  see partialRule
 * @param transferRule  which room a day with a transfer is charged at: HIGHER_TARIFF, LONGEST_STAY or END_OF_PERIOD
 */
public record RoomPolicy(String mode, LocalTime checkoutCutoff, int graceMinutes, String partialRule, int halfDayHours,
                         String transferRule) {

    public static final RoomPolicy DEFAULT = new RoomPolicy("CALENDAR_DAY", LocalTime.NOON, 60, "FULL", 6, "HIGHER_TARIFF");

    public boolean calendarDay() {
        return !"TWENTY_FOUR_HOUR".equals(mode);
    }

    public RoomPolicy withMode(String m) {
        return new RoomPolicy(m, checkoutCutoff, graceMinutes, partialRule, halfDayHours, transferRule);
    }

    public String serialize() {
        return "mode=" + mode + ";cutoff=" + checkoutCutoff + ";grace=" + graceMinutes + ";partial=" + partialRule
                + ";half=" + halfDayHours + ";transfer=" + transferRule;
    }

    public static RoomPolicy parse(String s) {
        if (s == null || s.isBlank()) {
            return DEFAULT;
        }
        Map<String, String> m = new LinkedHashMap<>();
        for (String part : s.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                m.put(part.substring(0, eq), part.substring(eq + 1));
            }
        }
        return new RoomPolicy(m.getOrDefault("mode", DEFAULT.mode()),
                LocalTime.parse(m.getOrDefault("cutoff", DEFAULT.checkoutCutoff().toString())),
                Integer.parseInt(m.getOrDefault("grace", String.valueOf(DEFAULT.graceMinutes()))),
                m.getOrDefault("partial", DEFAULT.partialRule()),
                Integer.parseInt(m.getOrDefault("half", String.valueOf(DEFAULT.halfDayHours()))),
                m.getOrDefault("transfer", DEFAULT.transferRule()));
    }

    /** Human-readable summary for statements and documents. */
    public String describe() {
        String base = calendarDay()
                ? "Calendar day; discharge day charged when leaving after " + checkoutCutoff
                : "Per 24 hours from admission; a last part within " + graceMinutes + " minutes is not charged";
        String partial = "HALF".equals(partialRule) ? "; up to " + halfDayHours + " h counted as half a day" : "";
        String transfer = switch (transferRule) {
            case "LONGEST_STAY" -> "; transfer day charged at the room occupied longest";
            case "END_OF_PERIOD" -> "; transfer day charged at the room occupied at the end of the day";
            default -> "; transfer day charged at the higher room tariff";
        };
        return base + partial + transfer;
    }
}
