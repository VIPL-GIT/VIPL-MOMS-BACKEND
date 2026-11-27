package com.tattvamedha.moms.administration.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.tattvamedha.moms.administration.entity.Staff;
import com.tattvamedha.moms.administration.exception.ForbiddenOperationException;
import com.tattvamedha.moms.administration.repository.StaffHospitalAssignmentRepository;
import com.tattvamedha.moms.common.authz.AuthzContext;
import com.tattvamedha.moms.common.authz.EffectiveAccess;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Phase 15: a multi-hospital administrator works with their second hospital's staff only when auth-service confirmed it. */
class StaffAccessGuardHospitalTest {

    final UUID tenant = UUID.randomUUID();
    final UUID home = UUID.randomUUID();
    final UUID second = UUID.randomUUID();
    final StaffAccessGuard guard = new StaffAccessGuard(mock(StaffHospitalAssignmentRepository.class));
    final CurrentActor admin = new CurrentActor(UUID.randomUUID(), null, null, tenant, home, false, Set.of("administration.read"));

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void confirmed(UUID hospital, boolean authorized) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(AuthzContext.ACCESS_ATTRIBUTE, new EffectiveAccess(admin.userId(), tenant, hospital, hospital, authorized,
                "s", Set.of(), Set.of(), List.of(home, second), Instant.now().plusSeconds(60), true));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private Staff staffAt(UUID hospital) {
        Staff s = new Staff();
        s.setId(UUID.randomUUID());
        s.setTenantId(tenant);
        s.setPrimaryHospitalId(hospital);
        return s;
    }

    @Test
    void ownHospitalAlwaysAndSecondHospitalOnlyWhenConfirmed() {
        assertThatCode(() -> guard.requireRead(admin, staffAt(home))).doesNotThrowAnyException();
        assertThatThrownBy(() -> guard.requireRead(admin, staffAt(second))).isInstanceOf(ForbiddenOperationException.class);
        assertThatThrownBy(() -> guard.requireHospitalScope(admin, tenant, second)).isInstanceOf(ForbiddenOperationException.class);

        confirmed(second, true);
        assertThatCode(() -> guard.requireRead(admin, staffAt(second))).doesNotThrowAnyException();
        assertThatCode(() -> guard.requireHospitalScope(admin, tenant, second)).doesNotThrowAnyException();
        assertThatThrownBy(() -> guard.requireHospitalScope(admin, tenant, UUID.randomUUID()))
                .isInstanceOf(ForbiddenOperationException.class).hasMessage("You do not have access to this hospital.");

        confirmed(second, false);
        assertThatThrownBy(() -> guard.requireRead(admin, staffAt(second))).isInstanceOf(ForbiddenOperationException.class);
    }
}
