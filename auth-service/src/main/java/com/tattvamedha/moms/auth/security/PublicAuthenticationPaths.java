package com.tattvamedha.moms.auth.security;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Central definition of unauthenticated Auth Service endpoints.
 *
 * <p>These endpoints intentionally use OTP/setup/refresh credentials carried in
 * the request body instead of an existing access-session bearer token. A stale
 * Authorization header must therefore never turn a permit-all endpoint into a
 * session-validation request.</p>
 */
public final class PublicAuthenticationPaths {

    private PublicAuthenticationPaths() {
    }

    public static boolean isPublic(HttpServletRequest request) {
        return request != null && isPublic(request.getRequestURI());
    }

    public static boolean isPublic(String requestUri) {
        if (requestUri == null || requestUri.isBlank()) {
            return false;
        }

        String path = requestUri.trim();

        return path.startsWith("/api/v1/public/healthcare-consumers/registration/")
                || path.startsWith("/api/v1/auth/otp/")
                || path.equals("/api/v1/auth/first-login/setup")
                || path.equals("/api/v1/auth/password/login")
                || path.startsWith("/api/v1/auth/password-reset/")
                || path.equals("/api/v1/auth/token/refresh")
                || path.equals("/actuator/health")
                || path.equals("/actuator/info")
                || path.equals("/error");
    }
}
