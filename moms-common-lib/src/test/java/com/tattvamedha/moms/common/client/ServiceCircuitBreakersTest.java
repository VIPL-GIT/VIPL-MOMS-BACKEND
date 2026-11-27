package com.tattvamedha.moms.common.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class ServiceCircuitBreakersTest {

    static final class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-16T00:00:00Z");
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    final MutableClock clock = new MutableClock();
    final ServiceCircuitBreakers breakers = new ServiceCircuitBreakers(3, Duration.ofSeconds(10), clock);

    @Test
    void opensAfterConsecutiveFailuresAndFailsFast() {
        breakers.onFailure("billing-service");
        breakers.onFailure("billing-service");
        assertThat(breakers.allow("billing-service")).isTrue();
        breakers.onFailure("billing-service");
        assertThat(breakers.state("billing-service")).isEqualTo(ServiceCircuitBreakers.State.OPEN);
        assertThat(breakers.allow("billing-service")).isFalse();
        // Other services are unaffected.
        assertThat(breakers.allow("pharmacy-service")).isTrue();
    }

    @Test
    void successResetsTheCount() {
        breakers.onFailure("x");
        breakers.onFailure("x");
        breakers.onSuccess("x");
        breakers.onFailure("x");
        breakers.onFailure("x");
        assertThat(breakers.allow("x")).isTrue();
    }

    @Test
    void halfOpenLetsExactlyOneTrialThroughThenClosesOrReopens() {
        for (int i = 0; i < 3; i++) breakers.onFailure("x");
        clock.now = clock.now.plusSeconds(11);
        assertThat(breakers.state("x")).isEqualTo(ServiceCircuitBreakers.State.HALF_OPEN);
        assertThat(breakers.allow("x")).isTrue();
        assertThat(breakers.allow("x")).isFalse(); // second concurrent caller still fails fast
        breakers.onFailure("x");                   // trial failed: open again for a full period
        assertThat(breakers.allow("x")).isFalse();
        clock.now = clock.now.plusSeconds(11);
        assertThat(breakers.allow("x")).isTrue();
        breakers.onSuccess("x");                   // trial succeeded: closed
        assertThat(breakers.state("x")).isEqualTo(ServiceCircuitBreakers.State.CLOSED);
        assertThat(breakers.allow("x")).isTrue();
        assertThat(breakers.allow("x")).isTrue();
    }
}
