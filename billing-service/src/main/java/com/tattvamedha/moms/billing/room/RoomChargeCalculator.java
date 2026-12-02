package com.tattvamedha.moms.billing.room;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Pure calculation of chargeable room periods from occupancy intervals (no I/O, so every policy case is unit tested).
 *
 * <p>A period is <em>closed</em> when nothing that happens later can change it: the day (or 24 hours) has ended, or
 * the stay has ended. Only closed periods are posted as charges; the open period is shown as provisional.
 */
public final class RoomChargeCalculator {

    private RoomChargeCalculator() {
    }

    /** One bed stay as recorded by admission-service. {@code to} is null while the patient is still in the bed. */
    public record Interval(UUID occupancyId, UUID wardId, String wardName, String wardType, String tariffClass,
                           UUID bedChargeServiceId, String roomLabel, String bedNumber, Instant from, Instant to) {
    }

    /** The part of an interval inside one period. */
    public record Segment(Interval interval, Instant from, Instant to) {
        public Duration duration() {
            return Duration.between(from, to);
        }
    }

    /**
     * @param key        stable id of the period within the admission (date for calendar days, "P{n}" for 24-hour periods)
     * @param priceDate  the date whose tariff applies
     * @param quantity   1, 0.5 or 0 (not charged; {@code note} says why)
     */
    public record Period(String key, Instant start, Instant end, LocalDate priceDate, List<Segment> segments,
                         BigDecimal quantity, boolean closed, String note) {
    }

    static final BigDecimal HALF = new BigDecimal("0.5");

    /**
     * @param stayEnd end of the chargeable stay (discharge, or the settlement time if earlier), or null while ongoing
     * @param until   the moment of calculation ("now"); nothing after it is counted
     */
    public static List<Period> periods(List<Interval> intervals, Instant stayEnd, Instant until, RoomPolicy policy, ZoneId zone) {
        List<Interval> sorted = intervals.stream().sorted(Comparator.comparing(Interval::from)).toList();
        List<Period> out = new ArrayList<>();
        if (sorted.isEmpty()) {
            return out;
        }
        Instant start = sorted.get(0).from();
        boolean ended = stayEnd != null && !stayEnd.isAfter(until);
        Instant effectiveEnd = ended ? stayEnd : until;
        if (!effectiveEnd.isAfter(start)) {
            effectiveEnd = start; // a stay of zero length still has its first period
        }
        if (policy.calendarDay()) {
            LocalDate first = start.atZone(zone).toLocalDate();
            LocalDate last = effectiveEnd.atZone(zone).toLocalDate();
            for (LocalDate d = first; !d.isAfter(last); d = d.plusDays(1)) {
                Instant dayStart = max(start, d.atStartOfDay(zone).toInstant());
                Instant nextMidnight = d.plusDays(1).atStartOfDay(zone).toInstant();
                Instant dayEnd = min(effectiveEnd, nextMidnight);
                boolean firstDay = d.equals(first);
                if (!firstDay && !dayEnd.isAfter(dayStart)) {
                    continue; // the stay ended exactly at midnight
                }
                boolean closed = ended || !nextMidnight.isAfter(until);
                BigDecimal qty = BigDecimal.ONE;
                String note = null;
                boolean lastPartial = dayEnd.isBefore(nextMidnight);
                if (!firstDay && lastPartial) {
                    LocalTime leftAt = dayEnd.atZone(zone).toLocalTime();
                    if (!leftAt.isAfter(policy.checkoutCutoff())) {
                        qty = BigDecimal.ZERO;
                        note = ended ? "Left at " + leftAt.withNano(0) + ", before the checkout time " + policy.checkoutCutoff()
                                : "Charged if the patient is still admitted after " + policy.checkoutCutoff();
                    } else if ("HALF".equals(policy.partialRule())
                            && !leftAt.isAfter(policy.checkoutCutoff().plusHours(policy.halfDayHours()))) {
                        qty = HALF;
                        note = "Half day (left by " + policy.checkoutCutoff().plusHours(policy.halfDayHours()) + ")";
                    }
                }
                out.add(new Period(d.toString(), dayStart, dayEnd, d, segments(sorted, dayStart, dayEnd), qty, closed, note));
            }
            return out;
        }
        int k = 0;
        for (Instant p = start; k == 0 || p.isBefore(effectiveEnd); p = p.plus(Duration.ofHours(24)), k++) {
            Instant pEnd = p.plus(Duration.ofHours(24));
            Instant segEnd = min(effectiveEnd, pEnd);
            boolean closed = ended || !pEnd.isAfter(until);
            BigDecimal qty = BigDecimal.ONE;
            String note = null;
            if (k > 0 && segEnd.isBefore(pEnd)) {
                Duration r = Duration.between(p, segEnd);
                if (r.toMinutes() <= policy.graceMinutes()) {
                    qty = BigDecimal.ZERO;
                    note = "Within the " + policy.graceMinutes() + "-minute grace period";
                } else if ("HALF".equals(policy.partialRule()) && r.compareTo(Duration.ofHours(policy.halfDayHours())) <= 0) {
                    qty = HALF;
                    note = "Half period (" + r.toHours() + " h " + r.toMinutesPart() + " min)";
                }
            }
            out.add(new Period("P" + (k + 1), p, segEnd, p.atZone(zone).toLocalDate(), segments(sorted, p, segEnd), qty, closed, note));
        }
        return out;
    }

    private static List<Segment> segments(List<Interval> intervals, Instant from, Instant to) {
        List<Segment> out = new ArrayList<>();
        for (Interval i : intervals) {
            Instant s = max(i.from(), from);
            Instant e = i.to() == null ? to : min(i.to(), to);
            if (e.isAfter(s) || (from.equals(to) && !i.from().isAfter(from) && (i.to() == null || i.to().isAfter(from)))) {
                out.add(new Segment(i, s, e.isAfter(s) ? e : s));
            }
        }
        if (out.isEmpty() && !intervals.isEmpty()) { // zero-length first period: the first bed
            Interval first = intervals.get(0);
            out.add(new Segment(first, from, to));
        }
        return out;
    }

    /**
     * The segment a period is charged at. {@code prices} gives each segment's unit price (null when its ward has no
     * room tariff); segments without a price are never chosen.
     */
    public static int choose(List<Segment> segments, List<BigDecimal> prices, String rule) {
        int best = -1;
        for (int i = 0; i < segments.size(); i++) {
            if (prices.get(i) == null) {
                continue;
            }
            if (best < 0) {
                best = i;
                continue;
            }
            int byPrice = prices.get(i).compareTo(prices.get(best));
            int byDuration = segments.get(i).duration().compareTo(segments.get(best).duration());
            boolean better = switch (rule) {
                case "LONGEST_STAY" -> byDuration > 0 || (byDuration == 0 && byPrice > 0);
                case "END_OF_PERIOD" -> !segments.get(i).to().isBefore(segments.get(best).to());
                default -> byPrice > 0 || (byPrice == 0 && byDuration > 0);
            };
            if (better) {
                best = i;
            }
        }
        return best;
    }

    private static Instant max(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
