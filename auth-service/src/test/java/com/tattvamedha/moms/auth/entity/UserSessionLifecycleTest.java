package com.tattvamedha.moms.auth.entity;

import com.tattvamedha.moms.auth.entity.enums.SessionStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserSessionLifecycleTest {

    @Test
    void activeSessionBecomesInactiveAfterRevocation() {
        Instant now = Instant.now();
        UserSession session = new UserSession();
        session.setExpiresAt(now.plusSeconds(300));

        assertThat(session.isActiveAt(now)).isTrue();

        session.revoke(SessionStatus.REVOKED, "Test revocation");

        assertThat(session.isActiveAt(now)).isFalse();
        assertThat(session.getRevokeReason()).isEqualTo("Test revocation");
        assertThat(session.getRevokedAt()).isNotNull();
    }

    @Test
    void expiredSessionIsNotActive() {
        Instant now = Instant.now();
        UserSession session = new UserSession();
        session.setExpiresAt(now.minusSeconds(1));

        assertThat(session.isActiveAt(now)).isFalse();
    }
}
