package com.tattvamedha.moms.billing.room;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.billing.room.RoomChargeCalculator.Interval;
import com.tattvamedha.moms.billing.room.RoomChargeCalculator.Period;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Phase 24: room periods for every billing policy, transfers, grace and half days (no I/O). */
class RoomChargeCalculatorTest {

    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    static final UUID GEN = UUID.randomUUID();
    static final UUID PVT = UUID.randomUUID();
    static final UUID ICU = UUID.randomUUID();

    static Instant at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 11, day, hour, minute).atZone(IST).toInstant();
    }

    static Interval bed(UUID service, String ward, Instant from, Instant to) {
        return new Interval(UUID.randomUUID(), UUID.randomUUID(), ward, ward.equals("ICU") ? "ICU" : "GENERAL", ward.toUpperCase(),
                service, "R1", "B1", from, to);
    }

    static List<Interval> tenDayStay() {
        return List.of(bed(GEN, "General", at(1, 10, 0), at(4, 14, 0)), bed(PVT, "Private", at(4, 14, 0), at(7, 9, 0)),
                bed(ICU, "ICU", at(7, 9, 0), null));
    }

    static BigDecimal price(Interval i) {
        return i.bedChargeServiceId() == GEN ? new BigDecimal("1000") : i.bedChargeServiceId() == PVT ? new BigDecimal("6000") : new BigDecimal("8000");
    }

    static List<String> chargedWards(List<Period> periods, String rule) {
        List<String> out = new ArrayList<>();
        for (Period p : periods) {
            List<BigDecimal> prices = p.segments().stream().map(s -> price(s.interval())).toList();
            int i = RoomChargeCalculator.choose(p.segments(), prices, rule);
            out.add(p.key() + "=" + p.segments().get(i).interval().wardName() + "x" + p.quantity().stripTrailingZeros().toPlainString());
        }
        return out;
    }

    @Test
    void calendarDayTenDayStayWithTwoTransfersAndMorningDischarge() {
        // Frozen at settlement on day 10 at 11:30, before the 12:00 checkout: day 10 is not charged.
        var periods = RoomChargeCalculator.periods(tenDayStay(), at(10, 11, 30), at(10, 11, 30), RoomPolicy.DEFAULT, IST);
        assertThat(periods).hasSize(10).allMatch(Period::closed);
        assertThat(chargedWards(periods, "HIGHER_TARIFF")).containsExactly(
                "2026-11-01=Generalx1", "2026-11-02=Generalx1", "2026-11-03=Generalx1",
                "2026-11-04=Privatex1", // transfer day: General 14 h, Private 10 h -> higher tariff
                "2026-11-05=Privatex1", "2026-11-06=Privatex1",
                "2026-11-07=ICUx1", "2026-11-08=ICUx1", "2026-11-09=ICUx1",
                "2026-11-10=ICUx0");
        assertThat(periods.get(9).note()).contains("before the checkout time");
    }

    @Test
    void transferRuleChoosesTheRoomForTheTransferDay() {
        var periods = RoomChargeCalculator.periods(tenDayStay(), at(10, 11, 30), at(10, 11, 30), RoomPolicy.DEFAULT, IST);
        assertThat(chargedWards(periods, "LONGEST_STAY").get(3)).isEqualTo("2026-11-04=Generalx1"); // 14 h in General
        assertThat(chargedWards(periods, "LONGEST_STAY").get(6)).isEqualTo("2026-11-07=ICUx1");      // 15 h in ICU
        assertThat(chargedWards(periods, "END_OF_PERIOD").get(3)).isEqualTo("2026-11-04=Privatex1");
    }

    @Test
    void dischargeAfterCheckoutIsChargedAndHalfDayRuleApplies() {
        List<Interval> stay = List.of(bed(GEN, "General", at(1, 10, 0), at(3, 15, 0)));
        var full = RoomChargeCalculator.periods(stay, at(3, 15, 0), at(5, 0, 0), RoomPolicy.DEFAULT, IST);
        assertThat(full).extracting(p -> p.quantity().stripTrailingZeros().toPlainString()).containsExactly("1", "1", "1");
        RoomPolicy half = new RoomPolicy("CALENDAR_DAY", LocalTime.NOON, 60, "HALF", 6, "HIGHER_TARIFF");
        var halfDay = RoomChargeCalculator.periods(stay, at(3, 15, 0), at(5, 0, 0), half, IST);
        assertThat(halfDay.get(2).quantity()).isEqualByComparingTo("0.5"); // left at 15:00, within 12:00 + 6 h
    }

    @Test
    void openDayIsProvisionalAndNeverPostedEarly() {
        List<Interval> stay = List.of(bed(GEN, "General", at(1, 10, 0), null));
        var periods = RoomChargeCalculator.periods(stay, null, at(2, 8, 0), RoomPolicy.DEFAULT, IST);
        assertThat(periods).hasSize(2);
        assertThat(periods.get(0).closed()).isTrue();
        assertThat(periods.get(1).closed()).isFalse(); // day 2 still running
        assertThat(periods.get(1).quantity()).isEqualByComparingTo("0"); // before checkout time: would not be charged if discharged now
        var later = RoomChargeCalculator.periods(stay, null, at(2, 18, 0), RoomPolicy.DEFAULT, IST);
        assertThat(later.get(1).closed()).isFalse();
        assertThat(later.get(1).quantity()).isEqualByComparingTo("1");
    }

    @Test
    void sameDayStayIsChargedOnce() {
        List<Interval> stay = List.of(bed(GEN, "Daycare", at(1, 9, 0), at(1, 17, 0)));
        var periods = RoomChargeCalculator.periods(stay, at(1, 17, 0), at(2, 0, 0), RoomPolicy.DEFAULT, IST);
        assertThat(periods).hasSize(1);
        assertThat(periods.get(0).quantity()).isEqualByComparingTo("1");
    }

    @Test
    void twentyFourHourPeriodsWithGraceAndHalf() {
        RoomPolicy h24 = new RoomPolicy("TWENTY_FOUR_HOUR", LocalTime.NOON, 60, "FULL", 6, "HIGHER_TARIFF");
        List<Interval> stay = List.of(bed(GEN, "General", at(1, 10, 0), at(3, 10, 45)));
        var p = RoomChargeCalculator.periods(stay, at(3, 10, 45), at(4, 0, 0), h24, IST);
        // 48 h 45 min: two full periods, then 45 min within the 60-minute grace.
        assertThat(p).extracting(x -> x.quantity().stripTrailingZeros().toPlainString()).containsExactly("1", "1", "0");
        List<Interval> longer = List.of(bed(GEN, "General", at(1, 10, 0), at(3, 14, 0)));
        RoomPolicy h24half = new RoomPolicy("TWENTY_FOUR_HOUR", LocalTime.NOON, 60, "HALF", 6, "HIGHER_TARIFF");
        var q = RoomChargeCalculator.periods(longer, at(3, 14, 0), at(4, 0, 0), h24half, IST);
        assertThat(q.get(2).quantity()).isEqualByComparingTo("0.5"); // 4 h past the second period
        assertThat(q.get(0).key()).isEqualTo("P1");
    }

    @Test
    void wardWithoutTariffIsNeverChosen() {
        Interval noTariff = new Interval(UUID.randomUUID(), UUID.randomUUID(), "Daycare", "DAYCARE", "GENERAL", null, null, "B1",
                at(1, 0, 0), at(1, 12, 0));
        Interval gen = bed(GEN, "General", at(1, 12, 0), null);
        var p = RoomChargeCalculator.periods(List.of(noTariff, gen), null, at(2, 1, 0), RoomPolicy.DEFAULT, IST).get(0);
        List<BigDecimal> prices = new ArrayList<>();
        prices.add(null);
        prices.add(new BigDecimal("1000"));
        assertThat(RoomChargeCalculator.choose(p.segments(), prices, "LONGEST_STAY")).isEqualTo(1);
    }

    @Test
    void policySnapshotRoundTrips() {
        RoomPolicy p = new RoomPolicy("TWENTY_FOUR_HOUR", LocalTime.of(11, 0), 90, "HALF", 5, "LONGEST_STAY");
        assertThat(RoomPolicy.parse(p.serialize())).isEqualTo(p);
        assertThat(RoomPolicy.parse(null)).isEqualTo(RoomPolicy.DEFAULT);
    }
}
