package com.tattvamedha.moms.auth.security;

import com.tattvamedha.moms.auth.exception.InvalidTokenException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Validates that the persisted session associated with an access JWT
 * is still active.
 *
 * This filter immediately rejects requests made using tokens whose
 * session has been logged out, expired, replaced, or administratively revoked.
 */
@Component
public class SessionValidationFilter extends OncePerRequestFilter {

    private static final Logger log =
            LoggerFactory.getLogger(SessionValidationFilter.class);

    private static final String SESSION_ID_CLAIM = "sessionId";
    private static final String SESSION_ID_FALLBACK_CLAIM = "sid";

    private final TokenSessionService sessions;
    private final ObjectMapper mapper;

    public SessionValidationFilter(
            TokenSessionService sessions,
            ObjectMapper mapper
    ) {
        this.sessions = sessions;
        this.mapper = mapper;
    }


    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return PublicAuthenticationPaths.isPublic(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain chain
    ) throws ServletException, IOException {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)
                || !authentication.isAuthenticated()) {

            chain.doFilter(request, response);
            return;
        }

        try {
            Jwt jwt = jwtAuthentication.getToken();

            // Service-to-service tokens (tokenType=SERVICE, authority internal.service) carry no user session.
            // They are accepted only on /internal/ endpoints, which are themselves restricted to internal.service.
            if ("SERVICE".equals(jwt.getClaimAsString("tokenType"))) {
                if (!request.getRequestURI().startsWith("/internal/")) {
                    throw new InvalidTokenException("Service tokens are not accepted on this endpoint");
                }
            } else {
                UUID userId = extractUserId(jwt);
                UUID sessionId = extractSessionId(jwt);

                sessions.validateActiveSession(userId, sessionId);
                sessions.touch(sessionId);

                log.debug(
                        "Session validation successful path={} userId={} sessionId={}",
                        request.getRequestURI(),
                        userId,
                        sessionId
                );
            }

        } catch (RuntimeException exception) {
            handleSessionValidationFailure(
                    request,
                    response,
                    exception
            );
            return;
        }
        // Outside the try: a downstream error (access denied, validation, a controller failure) must keep its
        // own status instead of being reported as an inactive session.
        chain.doFilter(request, response);
    }

    /**
     * Extracts the authenticated user ID from the JWT subject.
     */
    private UUID extractUserId(Jwt jwt) {
        String subject = jwt.getSubject();

        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT subject is missing"
            );
        }

        return parseUuid(subject, "user ID");
    }

    /**
     * Extracts the persisted session ID from the JWT.
     *
     * The application primarily uses the "sessionId" claim. The "sid"
     * claim is also supported for tokens generated using the standard
     * session-ID claim name.
     */
    private UUID extractSessionId(Jwt jwt) {
        String sessionIdValue = getStringClaim(
                jwt,
                SESSION_ID_CLAIM
        );

        if (sessionIdValue == null || sessionIdValue.isBlank()) {
            sessionIdValue = getStringClaim(
                    jwt,
                    SESSION_ID_FALLBACK_CLAIM
            );
        }

        if (sessionIdValue == null || sessionIdValue.isBlank()) {
            throw new IllegalArgumentException(
                    "Session ID claim is missing from the access token"
            );
        }

        return parseUuid(sessionIdValue, "session ID");
    }

    /**
     * Safely converts a JWT claim into a String.
     *
     * Reading the claim from getClaims() as Object avoids Java selecting
     * the String.valueOf(char[]) overload for a generic claim value.
     */
    private String getStringClaim(
            Jwt jwt,
            String claimName
    ) {
        Object claimValue = jwt.getClaims().get(claimName);

        if (claimValue == null) {
            return null;
        }

        return claimValue.toString();
    }

    /**
     * Safely converts a textual UUID value.
     */
    private UUID parseUuid(
            String value,
            String fieldName
    ) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(
                    "Invalid " + fieldName + " in access token",
                    exception
            );
        }
    }

    /**
     * Writes a standard 401 problem response when session validation fails.
     */
    private void handleSessionValidationFailure(
            HttpServletRequest request,
            HttpServletResponse response,
            RuntimeException exception
    ) throws IOException {

        log.warn(
                "Session validation rejected path={} exception={} reason={}",
                request.getRequestURI(),
                exception.getClass().getSimpleName(),
                exception.getMessage()
        );

        SecurityContextHolder.clearContext();

        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(
                MediaType.APPLICATION_PROBLEM_JSON_VALUE
        );
        response.setCharacterEncoding("UTF-8");

        Map<String, Object> body = new LinkedHashMap<>();

        body.put(
                "status",
                HttpServletResponse.SC_UNAUTHORIZED
        );
        body.put("code", "SESSION_INACTIVE");
        body.put(
                "detail",
                "The authenticated session is inactive or has been revoked"
        );
        body.put("path", request.getRequestURI());
        body.put("timestamp", Instant.now().toString());

        mapper.writeValue(
                response.getOutputStream(),
                body
        );
    }
}