package com.tattvamedha.moms.auth.security;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.stereotype.Component;

/**
 * Ignores bearer tokens on public authentication endpoints.
 *
 * <p>A mobile device may still have an expired or revoked access token from a
 * previous login. Spring Security normally attempts to authenticate any bearer
 * token before evaluating {@code permitAll}. If that stale token is accepted as
 * a JWT but references an inactive persisted session, the session filter can
 * return 401 before first-login setup reaches its controller. Public OTP,
 * first-login, password-login, password-reset and refresh endpoints
 * must instead rely only on their purpose-specific credentials.</p>
 */
@Component
public class PublicEndpointBearerTokenResolver implements BearerTokenResolver {

    private static final Logger log =
            LoggerFactory.getLogger(PublicEndpointBearerTokenResolver.class);

    private final DefaultBearerTokenResolver delegate =
            new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        if (PublicAuthenticationPaths.isPublic(request)) {
            if (request.getHeader("Authorization") != null) {
                log.debug(
                        "Ignoring bearer token on public authentication endpoint path={}",
                        request.getRequestURI());
            }
            return null;
        }
        return delegate.resolve(request);
    }
}
