package com.tattvamedha.moms.common.authz;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Phase 15: a multi-hospital staff member's second hospital is accepted only when auth-service confirmed it. */
class AuthzContextHospitalTest {

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOME = UUID.randomUUID();
    static final UUID SECOND = UUID.randomUUID();

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    static void requestWith(EffectiveAccess access) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (access != null) request.setAttribute(AuthzContext.ACCESS_ATTRIBUTE, access);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    static EffectiveAccess access(UUID tenant, UUID hospital, boolean authorized) {
        return new EffectiveAccess(UUID.randomUUID(), tenant, hospital, hospital, authorized, "s", Set.of(), Set.of(),
                List.of(HOME, SECOND), Instant.now().plusSeconds(60), true);
    }

    @Test
    void confirmedSecondHospitalIsAuthorised() {
        requestWith(access(TENANT, SECOND, true));
        assertThat(AuthzContext.hospitalAuthorized(TENANT, SECOND)).isTrue();
    }

    @Test
    void anythingElseIsNot() {
        requestWith(access(TENANT, SECOND, false));                       // auth-service refused it
        assertThat(AuthzContext.hospitalAuthorized(TENANT, SECOND)).isFalse();
        requestWith(access(TENANT, SECOND, true));
        assertThat(AuthzContext.hospitalAuthorized(TENANT, UUID.randomUUID())).isFalse();   // a different hospital
        assertThat(AuthzContext.hospitalAuthorized(UUID.randomUUID(), SECOND)).isFalse();   // another tenant
        assertThat(AuthzContext.hospitalAuthorized(TENANT, null)).isFalse();
        requestWith(null);                                                // no confirmation at all
        assertThat(AuthzContext.hospitalAuthorized(TENANT, SECOND)).isFalse();
    }
}
