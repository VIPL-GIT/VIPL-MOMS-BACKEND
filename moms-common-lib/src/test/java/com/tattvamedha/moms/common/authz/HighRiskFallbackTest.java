package com.tattvamedha.moms.common.authz;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Risk-based fallback: ordinary permissions survive an outage for a bounded time, high-risk ones fail closed. */
class HighRiskFallbackTest {

    final UUID user = UUID.randomUUID();
    final AtomicInteger calls = new AtomicInteger();
    volatile boolean authDown;

    final EffectiveAccessLoader auth = (u, h) -> {
        calls.incrementAndGet();
        if (authDown) {
            throw new IllegalStateException("auth-service unreachable");
        }
        return new EffectiveAccess(u, null, h, h, true, "g1.t0.u1",
                Set.of("billing.read", "billing.refund.approve", "hospital.facility.bed.delete"), Set.of(), List.of(), null, true);
    };

    private Set<String> granted(EffectiveAuthoritiesConverter converter) {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "HS256").subject(user.toString()).claim("username", "x").build();
        return converter.convert(jwt).stream().map(GrantedAuthority::getAuthority).collect(java.util.stream.Collectors.toSet());
    }

    @Test
    void patternsCoverDeletionApprovalsSigningAndPrivilegeChanges() {
        HighRiskPermissions h = new HighRiskPermissions(HighRiskPermissions.DEFAULTS);
        assertThat(h.isHighRisk("hospital.facility.bed.delete")).isTrue();
        assertThat(h.isHighRisk("billing.refund.approve")).isTrue();
        assertThat(h.isHighRisk("access.policy.tenant.manage")).isTrue();
        assertThat(h.isHighRisk("treatment.prescribe")).isTrue();
        assertThat(h.isHighRisk("administration.staff.access.manage")).isTrue();
        assertThat(h.isHighRisk("billing.read")).isFalse();
        assertThat(h.isHighRisk("appointment.book")).isFalse();
    }

    @Test
    void anUnverifiedSetIsConfirmedBeforeHighRiskPermissionsAreGranted() throws Exception {
        // No Redis: the local TTL (10 s) would normally serve the cached set.
        EffectiveAccessCache cache = new EffectiveAccessCache(auth, null, Duration.ofSeconds(10), Duration.ofSeconds(60),
                Duration.ofMinutes(5), 100);
        EffectiveAuthoritiesConverter converter = new EffectiveAuthoritiesConverter(cache);
        assertThat(granted(converter)).contains("billing.refund.approve");
        Thread.sleep(2100);
        int before = calls.get();
        assertThat(granted(converter)).contains("billing.refund.approve", "billing.read");
        assertThat(calls.get()).isEqualTo(before + 1);   // confirmed with auth-service before granting
    }

    @Test
    void whenAuthServiceIsDownHighRiskPermissionsAreWithheldButOrdinaryOnesKeepWorking() throws Exception {
        EffectiveAccessCache cache = new EffectiveAccessCache(auth, null, Duration.ofMillis(100), Duration.ofSeconds(60),
                Duration.ofMinutes(5), 100);
        EffectiveAuthoritiesConverter converter = new EffectiveAuthoritiesConverter(cache);
        granted(converter);
        authDown = true;
        Thread.sleep(2100);
        Set<String> now = granted(converter);
        assertThat(now).contains("billing.read");
        assertThat(now).doesNotContain("billing.refund.approve", "hospital.facility.bed.delete");
    }

    @Test
    void aFreshlyLoadedSetNeedsNoExtraCall() {
        EffectiveAccessCache cache = new EffectiveAccessCache(auth, null, Duration.ofSeconds(10), Duration.ofSeconds(60),
                Duration.ofMinutes(5), 100);
        EffectiveAuthoritiesConverter converter = new EffectiveAuthoritiesConverter(cache);
        granted(converter);
        granted(converter);
        assertThat(calls.get()).isEqualTo(1);
    }
}
