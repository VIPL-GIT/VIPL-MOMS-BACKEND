package com.tattvamedha.moms.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ProblemDetail;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Request mistakes become 4xx problem details with a code and a message without parameter or class names. */
class ProblemResponsesTest {

    final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/tenants/x");

    @Test
    void requestMistakesAreClientErrors() throws Exception {
        ProblemDetail missing = ProblemResponses.forRequestMistake(new MissingServletRequestParameterException("tenantId", "UUID"), request).orElseThrow();
        assertThat(missing.getStatus()).isEqualTo(400);
        assertThat(missing.getProperties()).containsEntry("code", "MISSING_PARAMETER");
        assertThat(missing.getDetail()).doesNotContain("tenantId");
        ProblemDetail method = ProblemResponses.forRequestMistake(new HttpRequestMethodNotSupportedException("PATCH", Set.of("GET")), request).orElseThrow();
        assertThat(method.getStatus()).isEqualTo(405);
        ProblemDetail path = ProblemResponses.forRequestMistake(new NoResourceFoundException(HttpMethod.GET, "/x", "x"), request).orElseThrow();
        assertThat(path.getStatus()).isEqualTo(404);
        assertThat(path.getProperties()).containsEntry("path", "/api/v1/tenants/x");
    }

    @Test
    void anythingElseIsLeftToTheCaller() {
        assertThat(ProblemResponses.forRequestMistake(new IllegalStateException("boom"), request)).isEmpty();
    }

    @Test
    void permissionsNotLoadedYetIsATemporaryProblemNotARefusal() {
        MockHttpServletRequest warmingUp = new MockHttpServletRequest("GET", "/api/v1/departments");
        warmingUp.setAttribute(com.tattvamedha.moms.common.authz.AuthzContext.UNAVAILABLE_ATTRIBUTE, Boolean.TRUE);
        ProblemDetail p = ProblemResponses.accessDenied(warmingUp);
        assertThat(p.getStatus()).isEqualTo(503);
        assertThat(p.getProperties()).containsEntry("code", "AUTHZ_UNAVAILABLE");

        ProblemDetail denied = ProblemResponses.accessDenied(new MockHttpServletRequest("GET", "/api/v1/departments"));
        assertThat(denied.getStatus()).isEqualTo(403);
        assertThat(denied.getProperties()).containsEntry("code", "ACCESS_DENIED");
        assertThat(denied.getDetail()).isEqualTo("You don't have permission to perform this action.");
    }
}
