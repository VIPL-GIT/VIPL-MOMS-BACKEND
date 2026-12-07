package com.tattvamedha.moms.tenant.licensing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Set;

/**
 * Pure subscription rules (no database): the status a subscription has on a given day, the end date of a period, and
 * the price. Everything here is unit-tested.
 *
 * <p>Stored statuses: TRIAL, ACTIVE, GRACE_PERIOD, EXPIRED (kept in step with the dates every day), SUSPENDED and
 * CANCELLED (set by the platform administrator). The effective status is always worked out from the dates, so a
 * subscription that ended an hour ago is treated as ended even before the daily job has written it.
 */
public final class SubscriptionLifecycle {

    public static final Set<String> STATUSES = Set.of("TRIAL", "ACTIVE", "GRACE_PERIOD", "EXPIRED", "SUSPENDED", "CANCELLED");
    public static final Set<String> PERIODS = Set.of("MONTHLY", "QUARTERLY", "HALF_YEARLY", "ANNUAL", "CUSTOM");
    public static final Set<String> POLICIES = Set.of("WARN_ONLY", "RESTRICT_ADMIN");

    private SubscriptionLifecycle() {
    }

    /** The status on {@code today}: SUSPENDED and CANCELLED stay; otherwise TRIAL/ACTIVE, GRACE_PERIOD or EXPIRED by date. */
    public static String effectiveStatus(String stored, boolean trial, LocalDate endsOn, int graceDays, LocalDate today) {
        if ("SUSPENDED".equals(stored) || "CANCELLED".equals(stored)) {
            return stored;
        }
        if (endsOn == null || !today.isAfter(endsOn)) {
            return trial ? "TRIAL" : "ACTIVE";
        }
        if (!today.isAfter(endsOn.plusDays(Math.max(graceDays, 0)))) {
            return "GRACE_PERIOD";
        }
        return "EXPIRED";
    }

    /** New hospitals (and reactivated ones) may take a licence only while the subscription is in force. */
    public static boolean allowsAllocation(String effective) {
        return "TRIAL".equals(effective) || "ACTIVE".equals(effective);
    }

    /** Patient care never stops; administrative changes stop after the grace period, if the policy says so. */
    public static boolean restrictsAdministration(String effective, String policy) {
        if ("WARN_ONLY".equals(policy)) return false;
        return "EXPIRED".equals(effective) || "SUSPENDED".equals(effective) || "CANCELLED".equals(effective);
    }

    /** The last day of a period that starts on {@code start} (inclusive). */
    public static LocalDate periodEnd(LocalDate start, String period, Integer customDays) {
        String p = period == null ? "" : period.toUpperCase(Locale.ROOT);
        LocalDate next = switch (p) {
            case "MONTHLY" -> start.plusMonths(1);
            case "QUARTERLY" -> start.plusMonths(3);
            case "HALF_YEARLY" -> start.plusMonths(6);
            case "ANNUAL" -> start.plusYears(1);
            case "CUSTOM" -> {
                if (customDays == null || customDays <= 0) throw new IllegalArgumentException("A custom period needs a number of days");
                yield start.plusDays(customDays);
            }
            default -> throw new IllegalArgumentException("Unknown billing period " + period);
        };
        return next.minusDays(1);
    }

    /** Where a renewal starts: the day after the current end, or today when the subscription has already ended. */
    public static LocalDate renewalStart(LocalDate endsOn, LocalDate today) {
        if (endsOn == null || endsOn.isBefore(today)) return today;
        return endsOn.plusDays(1);
    }

    /** Days left including today; negative once ended. */
    public static long daysLeft(LocalDate endsOn, LocalDate today) {
        return endsOn == null ? Long.MAX_VALUE : ChronoUnit.DAYS.between(today, endsOn) + 1;
    }

    /** Price of one period: base + licences × price per hospital, less discount, plus tax. */
    public record Price(BigDecimal subtotal, BigDecimal discount, BigDecimal tax, BigDecimal total) {
    }

    public static Price price(int licenses, BigDecimal perHospital, BigDecimal base, BigDecimal discountPercent, BigDecimal taxPercent) {
        BigDecimal per = nz(perHospital);
        BigDecimal subtotal = nz(base).add(per.multiply(BigDecimal.valueOf(Math.max(licenses, 0))));
        BigDecimal discount = subtotal.multiply(nz(discountPercent)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal taxable = subtotal.subtract(discount);
        BigDecimal tax = taxable.multiply(nz(taxPercent)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new Price(subtotal.setScale(2, RoundingMode.HALF_UP), discount, tax, taxable.add(tax).setScale(2, RoundingMode.HALF_UP));
    }

    /** The message shown when every licence is in use. */
    public static String exhaustedMessage(int purchased) {
        return "Your organisation has utilized all " + purchased + " purchased hospital license" + (purchased == 1 ? "" : "s")
                + ". Please purchase additional licenses or contact your service provider.";
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
