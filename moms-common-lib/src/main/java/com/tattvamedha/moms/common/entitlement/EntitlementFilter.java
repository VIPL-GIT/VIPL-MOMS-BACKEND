package com.tattvamedha.moms.common.entitlement;

import com.tattvamedha.moms.common.security.JsonSecurityErrorWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Checks staff requests against the organisation's subscription (after Spring Security, before the controller).
 * RBAC still decides who may do what; this decides what the organisation has bought.
 *
 * <ol>
 *   <li>A module the subscription does not include: changes are refused ({@code FEATURE_NOT_LICENSED}); reading is
 *       allowed so earlier records stay visible.</li>
 *   <li>The MOMS Staff app without the Staff mobile app feature: refused.</li>
 *   <li>Expired, suspended or cancelled with policy RESTRICT_ADMIN: changes in administrative areas are refused
 *       ({@code SUBSCRIPTION_RESTRICTED}); patient care (CARE areas) carries on.</li>
 * </ol>
 * Not checked: service tokens, platform administrators (no organisation), patients (their access is checked per
 * organisation by healthcare-consumer-service), licensing endpoints (an expired organisation must be able to ask for a
 * renewal) and internal endpoints. Every response carries the subscription status so the portal can warn early.
 */
public class EntitlementFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(EntitlementFilter.class);
    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");

    private final EntitlementService service;
    private final List<EntitlementRule> rules;
    private final String defaultFeature;
    private final String defaultCategory;
    private final List<EntitlementRule> exempt;

    public EntitlementFilter(EntitlementService service, List<EntitlementRule> rules, String defaultFeature, String defaultCategory,
                             List<String> exemptPatterns) {
        this.service = service;
        this.rules = rules;
        this.defaultFeature = defaultFeature == null || defaultFeature.isBlank() ? null : defaultFeature.trim();
        this.defaultCategory = defaultCategory == null || defaultCategory.isBlank() ? "CARE" : defaultCategory.trim().toUpperCase(Locale.ROOT);
        this.exempt = exemptPatterns.stream().map(p -> new EntitlementRule(p, null, null)).toList();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        UUID tenantId = staffTenant();
        if (tenantId == null || exempt.stream().anyMatch(r -> r.matches(path))) {
            chain.doFilter(request, response);
            return;
        }
        Entitlements e = service.get(tenantId);
        if (e.subscribed()) {
            response.setHeader(EntitlementKeys.HEADER_STATUS, e.status());
            if (e.endsOn() != null) response.setHeader(EntitlementKeys.HEADER_ENDS_ON, e.endsOn().toString());
        }
        String refusal = refusal(e, request.getMethod(), path, request.getHeader("X-Client-Application"));
        if (refusal != null) {
            String code = refusal.startsWith("FEATURE") ? "FEATURE_NOT_LICENSED" : "SUBSCRIPTION_RESTRICTED";
            log.info("Request refused by subscription tenantId={} code={} method={} path={}", tenantId, code, request.getMethod(), path);
            JsonSecurityErrorWriter.write(response, 403, code, refusal.substring(refusal.indexOf('|') + 1));
            return;
        }
        chain.doFilter(request, response);
    }

    /** Null when allowed; otherwise "KIND|message". Package-private for tests. */
    String refusal(Entitlements e, String method, String path, String clientApplication) {
        if (!e.subscribed()) return null;
        boolean read = READS.contains(method.toUpperCase(Locale.ROOT));
        if (clientApplication != null && "moms staff".equalsIgnoreCase(clientApplication.trim()) && !e.has("STAFF_MOBILE_APP")) {
            return "FEATURE|Your organisation's subscription does not include the MOMS Staff app. Use the web portal, or ask your administrator to add it.";
        }
        EntitlementRule rule = EntitlementRule.resolve(rules, path, defaultFeature, defaultCategory);
        // GATED modules (analytics, integrations) are closed entirely without the feature; others keep earlier records readable.
        boolean gated = "GATED".equals(rule.category());
        if ((!read || gated) && rule.feature() != null && !e.has(rule.feature())) {
            return "FEATURE|Your organisation's subscription does not include " + label(rule.feature())
                    + ". Earlier records can still be viewed. Contact your service provider to add it.";
        }
        if (!read && ("ADMIN".equals(rule.category()) || gated) && e.restrictsAdministration()) {
            return "SUBSCRIPTION|Your organisation's subscription is " + e.status().toLowerCase(Locale.ROOT).replace('_', ' ')
                    + ". Patient care continues, but administrative changes are paused until it is renewed. Contact your service provider.";
        }
        return null;
    }

    private static UUID staffTenant() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token)) return null;
        var jwt = token.getToken();
        if ("SERVICE".equalsIgnoreCase(String.valueOf(jwt.getClaims().get("tokenType")))) return null;
        if (Boolean.TRUE.equals(jwt.getClaimAsBoolean("primeSuperAdmin"))) return null;
        Object org = jwt.getClaims().get("organizationId");
        if (org == null || org.toString().isBlank()) return null;
        try {
            return UUID.fromString(org.toString());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    static String label(String feature) {
        String s = feature.toLowerCase(Locale.ROOT).replace('_', ' ');
        return switch (feature) {
            case "OPD_APPOINTMENTS" -> "OPD and appointments";
            case "IPD_BEDS" -> "IPD and bed management";
            case "ABDM" -> "ABDM integration";
            default -> Character.toUpperCase(s.charAt(0)) + s.substring(1);
        };
    }
}
