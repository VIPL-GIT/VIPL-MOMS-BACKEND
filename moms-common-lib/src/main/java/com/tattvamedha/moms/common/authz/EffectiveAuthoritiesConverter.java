package com.tattvamedha.moms.common.authz;

import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Turns a verified JWT into the granted authorities of the request.
 *
 * <p>Service tokens keep their {@code internal.service} authority. For signed-in users the permission codes are
 * NOT read from the token: they are the effective permissions resolved by auth-service for the hospital the
 * request is for (the token's hospital, or {@code X-Hospital-Id}), through {@link EffectiveAccessCache}. A
 * permission revoked after sign-in therefore stops working without waiting for the token to expire.
 *
 * <p>{@code moms.authz.source=token} switches back to the token's {@code authorities} claim. It exists only for
 * automated tests that run a single service without auth-service.
 */
public class EffectiveAuthoritiesConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private static final Logger log = LoggerFactory.getLogger(EffectiveAuthoritiesConverter.class);
    private static final String INTERNAL = "internal.service";

    private final EffectiveAccessCache cache;
    private final HighRiskPermissions highRisk;
    private final JwtGrantedAuthoritiesConverter tokenAuthorities = new JwtGrantedAuthoritiesConverter();

    /** @param cache null to use the token's authorities claim (tests only) */
    public EffectiveAuthoritiesConverter(EffectiveAccessCache cache) {
        this(cache, new HighRiskPermissions(HighRiskPermissions.DEFAULTS));
    }

    public EffectiveAuthoritiesConverter(EffectiveAccessCache cache, HighRiskPermissions highRisk) {
        this.cache = cache;
        this.highRisk = highRisk;
        tokenAuthorities.setAuthoritiesClaimName("authorities");
        tokenAuthorities.setAuthorityPrefix("");
        if (cache == null) {
            log.warn("moms.authz.source=token: permissions are read from access tokens. Use only for automated tests.");
        }
    }

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        if (cache == null || "SERVICE".equalsIgnoreCase(String.valueOf(jwt.getClaims().get("tokenType")))) {
            return tokenAuthorities.convert(jwt);
        }
        UUID userId;
        try {
            userId = UUID.fromString(jwt.getSubject());
        } catch (RuntimeException ex) {
            return List.of();
        }
        HttpServletRequest request = AuthzContext.request();
        UUID requested = requestedHospital(request);
        EffectiveAccess access;
        boolean withholdHighRisk = false;
        try {
            EffectiveAccessCache.Lookup lookup = cache.lookup(userId, requested);
            access = lookup.access();
            if (!lookup.verified() && access.active() && highRisk.anyHighRisk(access.permissions())) {
                // Risk-based fallback: ordinary permissions may come from the bounded cache, high-risk ones only
                // from a set confirmed now. Try once to confirm; if that fails, fail closed for those permissions.
                try {
                    access = cache.refresh(userId, requested);
                } catch (RuntimeException ex) {
                    withholdHighRisk = true;
                    log.warn("High-risk permissions withheld: current policy could not be confirmed userId={}", userId);
                }
            }
        } catch (AuthzUnavailableException ex) {
            log.error("Effective permissions could not be resolved userId={} hospitalId={}", userId, requested);
            if (request != null) {
                request.setAttribute(AuthzContext.UNAVAILABLE_ATTRIBUTE, Boolean.TRUE);
            }
            return List.of();
        }
        if (request != null) {
            request.setAttribute(AuthzContext.ACCESS_ATTRIBUTE, access);
            HttpServletResponse response = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes s
                    ? s.getResponse() : null;
            if (response != null && !response.isCommitted()) {
                response.setHeader(AuthzKeys.STAMP_HEADER, access.stamp());
            }
        }
        if (!access.active()) {
            return List.of();
        }
        List<GrantedAuthority> out = new ArrayList<>(access.permissions().size() + access.roles().size());
        for (String p : access.permissions()) {
            if (!INTERNAL.equals(p) && !(withholdHighRisk && highRisk.isHighRisk(p))) {
                out.add(new SimpleGrantedAuthority(p));
            }
        }
        if (withholdHighRisk && request != null) {
            request.setAttribute(AuthzContext.HIGH_RISK_WITHHELD_ATTRIBUTE, Boolean.TRUE);
        }
        for (String r : access.roles()) {
            out.add(new SimpleGrantedAuthority("ROLE_" + r));
        }
        return out;
    }

    private static UUID requestedHospital(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String value = request.getHeader(ScopeResolver.HOSPITAL_HEADER);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
