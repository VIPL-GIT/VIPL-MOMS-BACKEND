package com.tattvamedha.moms.common.security;

import com.tattvamedha.moms.common.web.TraceContext;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

/** Writes 401/403 responses from the security filter chain in the standard envelope format. */
public final class JsonSecurityErrorWriter {

    private JsonSecurityErrorWriter() {
    }

    public static AuthenticationEntryPoint entryPoint() {
        return (request, response, ex) -> write(response, 401, "UNAUTHORIZED",
                "Your session is not valid. Please sign in again.");
    }

    public static AccessDeniedHandler accessDenied() {
        return (request, response, ex) -> {
            if (com.tattvamedha.moms.common.authz.AuthzContext.unavailable(request)) {
                write(response, 503, "AUTHZ_UNAVAILABLE", "Access checks are temporarily unavailable. Please try again shortly.");
            } else if (com.tattvamedha.moms.common.authz.AuthzContext.clientStampOutdated(request)) {
                write(response, 403, "ACCESS_CHANGED", "Your access permissions have changed. Please refresh this page.");
            } else {
                write(response, 403, "ACCESS_DENIED", "You do not have permission to perform this action.");
            }
        };
    }

    public static void write(HttpServletResponse response, int status, String code, String message) throws IOException {
        String trace = TraceContext.currentTraceId();
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"success\":false,\"status\":" + status
                + ",\"code\":\"" + code + "\",\"message\":\"" + message + "\",\"timestamp\":\"" + Instant.now()
                + "\"" + (trace == null ? "" : ",\"traceId\":\"" + trace + "\"") + "}");
    }
}
