package com.tattvamedha.moms.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tattvamedha.moms.auth.config.AuthSecurityProperties;
import com.tattvamedha.moms.auth.dto.response.SecurityMaintenanceResponse;
import com.tattvamedha.moms.auth.service.ProfileSecurityService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Blocks ordinary protected APIs while a mandatory password change is pending. */
@Component
public class SecurityMaintenanceFilter extends OncePerRequestFilter {
    private final ProfileSecurityService profileSecurity;
    private final AuthSecurityProperties properties;
    private final ObjectMapper mapper;

    public SecurityMaintenanceFilter(
            ProfileSecurityService profileSecurity,
            AuthSecurityProperties properties,
            ObjectMapper mapper) {
        this.profileSecurity = profileSecurity;
        this.properties = properties;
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
            FilterChain chain) throws ServletException, IOException {
        if (!properties.isMaintenanceEnforcementEnabled() || isAllowed(request)) {
            chain.doFilter(request, response);
            return;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuth)
                || !authentication.isAuthenticated()) {
            chain.doFilter(request, response);
            return;
        }
        if ("SERVICE".equals(jwtAuth.getToken().getClaimAsString("tokenType"))) {
            // Service tokens have no user and no password to maintain; SessionValidationFilter confines them to /internal/.
            chain.doFilter(request, response);
            return;
        }
        UUID userId = UUID.fromString(jwtAuth.getToken().getSubject());
        SecurityMaintenanceResponse status = profileSecurity.maintenanceStatus(userId);
        if (!status.passwordChangeRequired()) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(428);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", 428);
        body.put("code", "SECURITY_MAINTENANCE_REQUIRED");
        body.put("detail", "Complete the required security maintenance before continuing");
        body.put("timestamp", Instant.now());
        body.put("passwordChangeRequired", status.passwordChangeRequired());
        body.put("maintenanceEndpoint", "/api/v1/profile/security/maintenance");
        body.put("passwordChangeEndpoint", "/api/v1/profile/password/change");
        mapper.writeValue(response.getOutputStream(), body);
    }

    private boolean isAllowed(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/api/v1/profile/security/maintenance")
                || (path.equals("/api/v1/profile/me") && "GET".equals(request.getMethod()))
                || path.equals("/api/v1/profile/password/change")
                || path.equals("/api/v1/auth/logout")
                || path.startsWith("/api/v1/auth/sessions")
                || path.startsWith("/actuator/");
    }
}
