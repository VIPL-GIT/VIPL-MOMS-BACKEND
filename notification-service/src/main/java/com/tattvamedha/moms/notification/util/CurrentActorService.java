package com.tattvamedha.moms.notification.util;

import com.tattvamedha.moms.notification.exception.NotificationValidationException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
public class CurrentActorService {
    public String actor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null ? "system" : authentication.getName();
    }

    public UUID requiredUserId() {
        String subject = actor();
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException ex) {
            throw new NotificationValidationException("INVALID_USER_SUBJECT", "JWT subject must be a UUID for user preference operations");
        }
    }

    /**
     * Tenant of the caller. auth-service issues the tenant as "organizationId"; "tenantId" is accepted for
     * compatibility. (Previously only "tenantId" was read, so tenant-scoped user tokens skipped the tenant check.)
     */
    public Optional<UUID> tenantClaim() {
        Optional<UUID> tenant = claimUuid("tenantId");
        return tenant.isPresent() ? tenant : claimUuid("organizationId");
    }

    public Optional<UUID> claimUuid(String claim) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) return Optional.empty();
        Object value = jwtAuthentication.getToken().getClaim(claim);
        if (value == null && claim.equals("tenantId")) value = jwtAuthentication.getToken().getClaim("tenant_id");
        if (value == null && claim.equals("hospitalId")) value = jwtAuthentication.getToken().getClaim("hospital_id");
        if (value == null) return Optional.empty();
        try {
            return Optional.of(UUID.fromString(String.valueOf(value)));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    public boolean hasAuthority(String authority) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(granted -> granted.getAuthority().equals(authority));
    }

    public boolean isPlatformAdmin() {
        return hasAuthority("platform.admin")
                || hasAuthority("notification.platform.read")
                || hasAuthority("notification.delivery.manage")
                || hasAuthority("platform.security.manage");
    }

    public void assertScope(UUID tenantId, UUID hospitalId) {
        if (!canAccessScope(tenantId, hospitalId)) {
            throw new AccessDeniedException("Requested tenant or hospital is outside the authenticated scope");
        }
    }



    /** Strict scope for notification operational records. Hospital-scoped actors cannot open global or other-hospital records by ID. */
    public void assertNotificationScope(UUID tenantId, UUID hospitalId) {
        if (isPlatformAdmin()) return;
        Optional<UUID> tenantClaim = tenantClaim();
        Optional<UUID> hospitalClaim = claimUuid("hospitalId");
        if (tenantClaim.isPresent() && !tenantClaim.get().equals(tenantId)) {
            throw new AccessDeniedException("Notification is outside the authenticated tenant scope");
        }
        if (hospitalClaim.isPresent() && !hospitalClaim.get().equals(hospitalId)) {
            throw new AccessDeniedException("Notification is outside the authenticated hospital scope");
        }
    }

    public void assertWriteScope(UUID tenantId, UUID hospitalId) {
        if (isPlatformAdmin()) return;
        Optional<UUID> tenantClaim = tenantClaim();
        Optional<UUID> hospitalClaim = claimUuid("hospitalId");
        if (tenantClaim.isPresent() && (tenantId == null || !tenantClaim.get().equals(tenantId))) {
            throw new AccessDeniedException("A tenant-scoped token must write only inside its tenant");
        }
        if (hospitalClaim.isPresent() && (hospitalId == null || !hospitalClaim.get().equals(hospitalId))) {
            throw new AccessDeniedException("A hospital-scoped token must write only inside its hospital");
        }
    }

    public boolean canAccessScope(UUID tenantId, UUID hospitalId) {
        if (isPlatformAdmin()) return true;
        Optional<UUID> tenantClaim = tenantClaim();
        Optional<UUID> hospitalClaim = claimUuid("hospitalId");
        if (tenantClaim.isPresent() && tenantId != null && !tenantClaim.get().equals(tenantId)) return false;
        return hospitalClaim.isEmpty() || hospitalId == null || hospitalClaim.get().equals(hospitalId);
    }

    public UUID effectiveTenantId(UUID requested) {
        Optional<UUID> claim = tenantClaim();
        if (requested != null) assertScope(requested, null);
        return isPlatformAdmin() || claim.isEmpty() ? requested : claim.get();
    }

    public UUID effectiveHospitalId(UUID requested) {
        Optional<UUID> claim = claimUuid("hospitalId");
        if (requested != null) assertScope(null, requested);
        return isPlatformAdmin() || claim.isEmpty() ? requested : claim.get();
    }
}
