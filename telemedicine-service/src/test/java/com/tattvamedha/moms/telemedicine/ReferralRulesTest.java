package com.tattvamedha.moms.telemedicine;

import static org.assertj.core.api.Assertions.assertThat;

import com.tattvamedha.moms.telemedicine.config.ReferralProperties;
import com.tattvamedha.moms.telemedicine.entity.TeleRosterEntry;
import com.tattvamedha.moms.telemedicine.entity.enums.ReferralPriority;
import com.tattvamedha.moms.telemedicine.entity.enums.TeleReferralStatus;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class ReferralRulesTest {

    @Test
    void responseTargetsDefaultByPriority() {
        ReferralProperties p = new ReferralProperties(null, null, null, null, null);
        assertThat(p.target(ReferralPriority.EMERGENCY)).isEqualTo(Duration.ofMinutes(30));
        assertThat(p.target(ReferralPriority.URGENT)).isEqualTo(Duration.ofHours(4));
        assertThat(p.target(ReferralPriority.ROUTINE)).isEqualTo(Duration.ofHours(24));
        assertThat(p.autoEscalate()).isTrue();
        assertThat(p.maxEscalations()).isEqualTo(2);
        assertThat(new ReferralProperties(null, null, null, false, 99).maxEscalations()).isEqualTo(5);
    }

    @Test
    void rosterOnDutyWindow() {
        TeleRosterEntry e = new TeleRosterEntry();
        e.setActive(true);
        e.setDayOfWeek(DayOfWeek.MONDAY);
        e.setStartTime(LocalTime.of(10, 0));
        e.setEndTime(LocalTime.of(13, 0));
        assertThat(e.onDutyAt(DayOfWeek.MONDAY, LocalTime.of(10, 0))).isTrue();
        assertThat(e.onDutyAt(DayOfWeek.MONDAY, LocalTime.of(12, 59))).isTrue();
        assertThat(e.onDutyAt(DayOfWeek.MONDAY, LocalTime.of(13, 0))).isFalse();
        assertThat(e.onDutyAt(DayOfWeek.TUESDAY, LocalTime.of(11, 0))).isFalse();
        e.setDayOfWeek(null);   // every day
        assertThat(e.onDutyAt(DayOfWeek.SUNDAY, LocalTime.of(11, 0))).isTrue();
        e.setActive(false);
        assertThat(e.onDutyAt(DayOfWeek.SUNDAY, LocalTime.of(11, 0))).isFalse();
    }

    @Test
    void openStatuses() {
        assertThat(TeleReferralStatus.REQUESTED.open()).isTrue();
        assertThat(TeleReferralStatus.ACCEPTED.open()).isTrue();
        assertThat(TeleReferralStatus.ADVISED.open()).isFalse();   // only the spoke closing it remains
        assertThat(TeleReferralStatus.CLOSED.open()).isFalse();
        assertThat(TeleReferralStatus.DECLINED.open()).isFalse();
        assertThat(TeleReferralStatus.CANCELLED.open()).isFalse();
    }
}
