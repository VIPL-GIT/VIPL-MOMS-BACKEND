package com.tattvamedha.moms.common.authz;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** The effective access resolved for the current HTTP request, if any. */
public final class AuthzContext {

    public static final String ACCESS_ATTRIBUTE = AuthzContext.class.getName() + ".ACCESS";
    public static final String UNAVAILABLE_ATTRIBUTE = AuthzContext.class.getName() + ".UNAVAILABLE";
    /** Set when high-risk permissions were withheld because the current policy could not be confirmed. */
    public static final String HIGH_RISK_WITHHELD_ATTRIBUTE = AuthzContext.class.getName() + ".HIGH_RISK_WITHHELD";

    private AuthzContext() {
    }

    public static Optional<EffectiveAccess> current() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return Optional.empty();
        }
        Object value = attrs.getAttribute(ACCESS_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return value instanceof EffectiveAccess access ? Optional.of(access) : Optional.empty();
    }

    /**
     * True when auth-service confirmed, for this request, that the user may work in {@code hospitalId} of
     * {@code tenantId} (a multi-hospital staff member working in a hospital other than the one in their token).
     * The confirmation is for the hospital the request was sent for ({@code X-Hospital-Id}), so a hospital named
     * only in a query parameter is never authorised by it.
     */
    public static boolean hospitalAuthorized(java.util.UUID tenantId, java.util.UUID hospitalId) {
        if (tenantId == null || hospitalId == null) {
            return false;
        }
        return current().filter(a -> a.hospitalAuthorized() && hospitalId.equals(a.hospitalId())
                && tenantId.equals(a.tenantId())).isPresent();
    }

    /** True when the request was refused because permissions could not be established reliably. */
    public static boolean unavailable(HttpServletRequest request) {
        return request != null && (request.getAttribute(UNAVAILABLE_ATTRIBUTE) != null
                || request.getAttribute(HIGH_RISK_WITHHELD_ATTRIBUTE) != null);
    }

    /** True when the client says it rendered its screen from a different policy stamp than the one now in force. */
    public static boolean clientStampOutdated(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String client = request.getHeader(AuthzKeys.STAMP_HEADER);
        Object access = request.getAttribute(ACCESS_ATTRIBUTE);
        return client != null && !client.isBlank() && access instanceof EffectiveAccess a && !client.equals(a.stamp());
    }

    static HttpServletRequest request() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes s ? s.getRequest() : null;
    }
}
