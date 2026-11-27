package com.tattvamedha.moms.common.client;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One circuit breaker per downstream service. After {@code failureThreshold} consecutive failures (timeouts,
 * connection errors, 5xx — never 4xx, which are the caller's fault) the circuit opens: calls fail at once for
 * {@code openFor}, so a slow or dead service cannot tie up every request thread of its callers. After that one
 * trial call is let through (half-open); success closes the circuit, failure re-opens it.
 *
 * <p>Written in-house because resilience4j is not available in this build's offline repository; the semantics
 * match its count-based breaker with a permitted-calls-in-half-open of 1.
 */
public class ServiceCircuitBreakers {

    private static final Logger log = LoggerFactory.getLogger(ServiceCircuitBreakers.class);

    public enum State { CLOSED, OPEN, HALF_OPEN }

    private final int failureThreshold;
    private final long openForMillis;
    private final Clock clock;
    private final Map<String, Breaker> breakers = new ConcurrentHashMap<>();

    public ServiceCircuitBreakers(int failureThreshold, Duration openFor) {
        this(failureThreshold, openFor, Clock.systemUTC());
    }

    public ServiceCircuitBreakers(int failureThreshold, Duration openFor, Clock clock) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openForMillis = Math.max(100, openFor.toMillis());
        this.clock = clock;
    }

    private final class Breaker {
        final AtomicInteger failures = new AtomicInteger();
        final AtomicLong openedAt = new AtomicLong(-1);
        final AtomicBoolean trialInFlight = new AtomicBoolean();
    }

    /** {@code true} if a call to {@code service} may go out now. */
    public boolean allow(String service) {
        Breaker b = breakers.computeIfAbsent(service, s -> new Breaker());
        long opened = b.openedAt.get();
        if (opened < 0) {
            return true;
        }
        if (clock.millis() - opened < openForMillis) {
            return false;
        }
        // Half-open: exactly one trial call.
        return b.trialInFlight.compareAndSet(false, true);
    }

    public void onSuccess(String service) {
        Breaker b = breakers.computeIfAbsent(service, s -> new Breaker());
        b.failures.set(0);
        b.trialInFlight.set(false);
        if (b.openedAt.getAndSet(-1) >= 0) {
            log.info("Circuit closed service={}", service);
        }
    }

    public void onFailure(String service) {
        Breaker b = breakers.computeIfAbsent(service, s -> new Breaker());
        int n = b.failures.incrementAndGet();
        boolean trial = b.trialInFlight.getAndSet(false);
        if (trial || n >= failureThreshold) {
            long previous = b.openedAt.getAndSet(clock.millis());
            if (previous < 0 || trial) {
                log.warn("Circuit opened service={} consecutiveFailures={} openForMs={}", service, n, openForMillis);
            }
        }
    }

    public State state(String service) {
        Breaker b = breakers.get(service);
        if (b == null || b.openedAt.get() < 0) {
            return State.CLOSED;
        }
        return clock.millis() - b.openedAt.get() < openForMillis ? State.OPEN : State.HALF_OPEN;
    }
}
