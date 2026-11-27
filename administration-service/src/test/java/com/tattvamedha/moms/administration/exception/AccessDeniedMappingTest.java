package com.tattvamedha.moms.administration.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authorization.AuthorizationDeniedException;

/** Regression: @PreAuthorize denials used to fall into the catch-all handler and return 500. */
class AccessDeniedMappingTest {

    @Test
    void methodSecurityDenialIsForbiddenNotServerError() {
        var request = new MockHttpServletRequest("GET", "/api/v1/anything");
        var problem = new GlobalExceptionHandler().accessDenied(new AuthorizationDeniedException("Access Denied"), request);
        assertThat(problem.getStatus()).isEqualTo(403);
        assertThat(problem.getDetail()).doesNotContain("Exception");
    }
}
