package com.tattvamedha.moms.telemedicine.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.telemedicine.entity.TeleSession;
import com.tattvamedha.moms.telemedicine.entity.enums.ConsentMode;
import com.tattvamedha.moms.telemedicine.entity.enums.SessionStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SessionLifecycleTest {

    private final Instant now = Instant.parse("2026-12-10T05:00:00Z");

    @Test
    void doctorAloneIsWaiting() {
        TeleSession s = new TeleSession();
        s.setDoctorJoinedAt(now);
        TeleSessionService.advance(s, now);
        assertThat(s.getStatus()).isEqualTo(SessionStatus.WAITING);
        assertThat(s.getStartedAt()).isNull();
    }

    @Test
    void goesLiveWhenDoctorAndPatientAreInWithConsent() {
        TeleSession s = new TeleSession();
        s.setPatientJoinedAt(now);
        s.setConsentMode(ConsentMode.PATIENT_INITIATED);
        TeleSessionService.advance(s, now);
        assertThat(s.getStatus()).isEqualTo(SessionStatus.WAITING);

        Instant later = now.plusSeconds(90);
        s.setDoctorJoinedAt(later);
        TeleSessionService.advance(s, later);
        assertThat(s.getStatus()).isEqualTo(SessionStatus.LIVE);
        assertThat(s.getStartedAt()).isEqualTo(later);

        // Re-joining after a dropped connection keeps the original start time.
        TeleSessionService.advance(s, later.plusSeconds(300));
        assertThat(s.getStartedAt()).isEqualTo(later);
    }

    @Test
    void neverLiveWithoutConsent() {
        TeleSession s = new TeleSession();
        s.setDoctorJoinedAt(now);
        s.setAssistedJoinedAt(now);
        TeleSessionService.advance(s, now);
        assertThat(s.getStatus()).isEqualTo(SessionStatus.WAITING);
    }

    @Test
    void closedSessionsRefuseChanges() {
        TeleSession s = new TeleSession();
        s.setStatus(SessionStatus.ENDED);
        assertThatThrownBy(() -> TeleSessionService.requireOpen(s)).isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void doctorNameIsPrefixedOnce() {
        assertThat(TeleSessionService.doctorDisplayName("Asha Rao")).isEqualTo("Dr. Asha Rao");
        assertThat(TeleSessionService.doctorDisplayName("Dr. Asha Rao")).isEqualTo("Dr. Asha Rao");
        assertThat(TeleSessionService.doctorDisplayName(null)).isEqualTo("Doctor");
    }
}
