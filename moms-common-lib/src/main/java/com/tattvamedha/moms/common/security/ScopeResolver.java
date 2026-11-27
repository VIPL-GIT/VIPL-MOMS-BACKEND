package com.tattvamedha.moms.common.security;

import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Resolves the tenant/hospital boundary of the current request from trusted token data.
 *
 * <ul>
 *   <li>Hospital-scoped user (token carries hospitalId): that hospital, always. A different
 *       {@code X-Hospital-Id} is rejected - users cannot hop hospitals by editing a header.</li>
 *   <li>Tenant-scoped user (organizationId, no hospitalId): must name a hospital via {@code X-Hospital-Id};
 *       hospital-service must confirm the hospital belongs to the user's tenant.</li>
 *   <li>Prime super admin: must name {@code X-Hospital-Id}; the tenant is taken from hospital-service.</li>
 *   <li>Internal service token: trusts {@code X-Tenant-Id}/{@code X-Hospital-Id} (only services can mint these).</li>
 * </ul>
 * Any lookup failure fails closed.
 */
public class ScopeResolver {

    public static final String TENANT_HEADER = "X-Tenant-Id";
    public static final String HOSPITAL_HEADER = "X-Hospital-Id";

    private static final Logger log = LoggerFactory.getLogger(ScopeResolver.class);

    private final HospitalDirectory directory;

    public ScopeResolver(HospitalDirectory directory) {
        this.directory = directory;
    }

    /** Set only by {@link #asPatientApp}; MOMS Patient app requests carry no hospital in their sign-in. */
    private static final ThreadLocal<Scope> PATIENT_APP_SCOPE = new ThreadLocal<>();

    /** The organisation that owns a hospital (for MOMS Patient app requests, which name the hospital). */
    public UUID tenantOfHospital(UUID hospitalId) {
        return directory.tenantOf(hospitalId).orElseThrow(() -> new ResourceNotFoundException("Hospital"));
    }

    /**
     * Runs {@code work} in the scope of {@code hospitalId} for a MOMS Patient app request. Callers must first check the
     * patient link with {@code PatientSelfAccess} and that the link's organisation owns this hospital; the override
     * lasts only for this call on this thread.
     */
    public <T> T asPatientApp(UUID hospitalId, java.util.function.Supplier<T> work) {
        Scope scope = new Scope(tenantOfHospital(hospitalId), hospitalId, ActorResolver.current());
        PATIENT_APP_SCOPE.set(scope);
        try {
            return work.get();
        } finally {
            PATIENT_APP_SCOPE.remove();
        }
    }

    /** Hospital-level scope (most clinical and operational data). */
    public Scope hospitalScope() {
        Scope patientApp = PATIENT_APP_SCOPE.get();
        if (patientApp != null) {
            return patientApp;
        }
        CurrentActor actor = ActorResolver.current();
        UUID headerHospital = header(HOSPITAL_HEADER);
        Scope scope;
        if (actor.serviceAccount()) {
            UUID tenant = header(TENANT_HEADER);
            if (tenant == null || headerHospital == null) {
                throw new BusinessRuleException("SCOPE_HEADERS_REQUIRED",
                        "Internal calls must carry X-Tenant-Id and X-Hospital-Id");
            }
            scope = new Scope(tenant, headerHospital, actor);
        } else if (actor.hospitalId() != null) {
            if (actor.tenantId() == null) {
                throw new ScopeViolationException("TENANT_ACCESS_VIOLATION", "Your account has no organization assigned.");
            }
            if (headerHospital != null && !headerHospital.equals(actor.hospitalId())) {
                // Multi-hospital staff: another hospital is allowed only when auth-service confirmed an active
                // assignment there for this request (the permissions of the request are that hospital's).
                boolean assigned = com.tattvamedha.moms.common.authz.AuthzContext.current()
                        .filter(a -> a.hospitalAuthorized() && headerHospital.equals(a.hospitalId())
                                && Objects.equals(a.tenantId(), actor.tenantId()))
                        .isPresent();
                if (!assigned) {
                    log.warn("Rejected cross-hospital access attempt userId={} tokenHospital={} requestedHospital={}",
                            actor.userId(), actor.hospitalId(), headerHospital);
                    throw new ScopeViolationException("HOSPITAL_ACCESS_VIOLATION",
                            "You are not authorized to access data of the selected hospital.");
                }
                scope = new Scope(actor.tenantId(), headerHospital, actor);
            } else {
                scope = new Scope(actor.tenantId(), actor.hospitalId(), actor);
            }
        } else if (actor.tenantId() != null || actor.primeSuperAdmin()) {
            if (headerHospital == null) {
                throw new BusinessRuleException("HOSPITAL_CONTEXT_REQUIRED",
                        "Please select a hospital before performing this operation.");
            }
            UUID owner = directory.tenantOf(headerHospital)
                    .orElseThrow(() -> new ResourceNotFoundException("Hospital"));
            if (!actor.primeSuperAdmin() && !Objects.equals(owner, actor.tenantId())) {
                log.warn("Rejected cross-tenant hospital access userId={} tenant={} hospital={}",
                        actor.userId(), actor.tenantId(), headerHospital);
                throw new ScopeViolationException("TENANT_ACCESS_VIOLATION",
                        "The selected hospital does not belong to your organization.");
            }
            scope = new Scope(owner, headerHospital, actor);
        } else {
            throw new ScopeViolationException("TENANT_ACCESS_VIOLATION", "Your account has no organization assigned.");
        }
        MDC.put("tenantId", scope.tenantId().toString());
        MDC.put("hospitalId", scope.hospitalId().toString());
        return scope;
    }

    /** Tenant-level scope (tenant-wide masters such as the medicine catalog). */
    public UUID tenantScope() {
        CurrentActor actor = ActorResolver.current();
        if (actor.serviceAccount() || actor.primeSuperAdmin()) {
            UUID tenant = header(TENANT_HEADER);
            if (tenant == null) {
                UUID hospital = header(HOSPITAL_HEADER);
                if (hospital != null) {
                    return directory.tenantOf(hospital).orElseThrow(() -> new ResourceNotFoundException("Hospital"));
                }
                throw new BusinessRuleException("TENANT_CONTEXT_REQUIRED", "Please select an organization first.");
            }
            return tenant;
        }
        if (actor.tenantId() == null) {
            throw new ScopeViolationException("TENANT_ACCESS_VIOLATION", "Your account has no organization assigned.");
        }
        UUID headerTenant = header(TENANT_HEADER);
        if (headerTenant != null && !headerTenant.equals(actor.tenantId())) {
            throw new ScopeViolationException("TENANT_ACCESS_VIOLATION", "You are not authorized to access this organization.");
        }
        MDC.put("tenantId", actor.tenantId().toString());
        return actor.tenantId();
    }

    /**
     * Guards a loaded record against IDOR: a record outside scope is reported as "not found" so its existence is
     * not disclosed.
     */
    public static void assertInScope(Scope scope, UUID recordTenant, UUID recordHospital, String label) {
        if (!Objects.equals(scope.tenantId(), recordTenant) || !Objects.equals(scope.hospitalId(), recordHospital)) {
            throw new ResourceNotFoundException(label);
        }
    }

    private static UUID header(String name) {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof ServletRequestAttributes servlet)) {
            return null;
        }
        HttpServletRequest request = servlet.getRequest();
        String value = request.getHeader(name);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_SCOPE_HEADER", name + " must be a valid identifier");
        }
    }
}
