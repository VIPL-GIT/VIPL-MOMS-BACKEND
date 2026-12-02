package com.tattvamedha.moms.consumer.abha;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * ABHA panel of a patient record (staff), the patient app's "My ABHA", and the internal reads integration-service
 * uses for ABDM exchanges. Responses carry masked identifiers only, except the internal identity read.
 */
@RestController
public class AbhaLinkController {

    private static final String BASE = "/api/v1/healthcare-consumers/patients/{patientId}/abha";

    private final AbhaLinkService links;
    private final ScopeResolver scopes;
    private final com.tattvamedha.moms.consumer.selfservice.PatientAppLinkService appLinks;
    private final AuditPublisher audit;

    public AbhaLinkController(AbhaLinkService links, ScopeResolver scopes,
                              com.tattvamedha.moms.consumer.selfservice.PatientAppLinkService appLinks, AuditPublisher audit) {
        this.links = links;
        this.scopes = scopes;
        this.appLinks = appLinks;
        this.audit = audit;
    }

    public record ReviewRequest(@NotNull(message = "Verify the ABHA first") UUID verificationId) {
    }

    public record ConfirmRequest(@NotNull(message = "Choose the ABHA to link") UUID linkId,
                                 @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
    }

    public record RevokeRequest(@Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
    }

    public record MatchRequest(String abhaNumber, String abhaAddress) {
    }

    @GetMapping(BASE)
    @PreAuthorize("hasAuthority('healthcare.consumer.read')")
    public ApiResponse<AbhaLinkService.AbhaSummary> get(@PathVariable UUID patientId) {
        Scope scope = scopes.hospitalScope();
        links.assertRegistered(scope.tenantId(), scope.hospitalId(), patientId);
        return ApiResponse.ok(links.summary(scope.tenantId(), patientId));
    }

    @GetMapping(BASE + "/history")
    @PreAuthorize("hasAuthority('healthcare.consumer.read')")
    public ApiResponse<List<AbhaLinkService.LinkEvent>> history(@PathVariable UUID patientId) {
        Scope scope = scopes.hospitalScope();
        links.assertRegistered(scope.tenantId(), scope.hospitalId(), patientId);
        return ApiResponse.ok(links.history(scope.tenantId(), patientId));
    }

    @PostMapping(BASE + "/review")
    @PreAuthorize("hasAnyAuthority('abdm.abha.link', 'abdm.abha.verify')")
    public ApiResponse<AbhaLinkService.Review> review(@PathVariable UUID patientId, @Valid @RequestBody ReviewRequest r) {
        Scope scope = scopes.hospitalScope();
        links.assertRegistered(scope.tenantId(), scope.hospitalId(), patientId);
        return ApiResponse.ok("ABHA_REVIEWED", "Check the details before linking.",
                links.review(scope.tenantId(), scope.hospitalId(), patientId, r.verificationId(), false));
    }

    @PostMapping(BASE + "/confirm")
    @PreAuthorize("hasAuthority('abdm.abha.link')")
    public ApiResponse<AbhaLinkService.AbhaSummary> confirm(@PathVariable UUID patientId, @Valid @RequestBody ConfirmRequest r) {
        Scope scope = scopes.hospitalScope();
        links.assertRegistered(scope.tenantId(), scope.hospitalId(), patientId);
        return ApiResponse.ok("ABHA_LINKED", "ABHA linked to this patient. The UHID is unchanged.",
                links.confirm(scope.tenantId(), patientId, r.linkId(), r.reason()));
    }

    @PostMapping(BASE + "/revoke")
    @PreAuthorize("hasAuthority('abdm.abha.link')")
    public ApiResponse<AbhaLinkService.AbhaSummary> revoke(@PathVariable UUID patientId, @Valid @RequestBody RevokeRequest r) {
        Scope scope = scopes.hospitalScope();
        links.assertRegistered(scope.tenantId(), scope.hospitalId(), patientId);
        return ApiResponse.ok("ABHA_LINK_REVOKED", "ABHA link removed.", links.revoke(scope.tenantId(), patientId, r.reason()));
    }

    @GetMapping("/api/v1/healthcare-consumers/abha/verifications/{verificationId}/matches")
    @PreAuthorize("hasAnyAuthority('abdm.abha.verify', 'abdm.scan_share')")
    public ApiResponse<List<Map<String, Object>>> matches(@PathVariable UUID verificationId) {
        Scope scope = scopes.hospitalScope();
        return ApiResponse.ok(links.matchesForVerification(scope.tenantId(), scope.hospitalId(), verificationId));
    }

    // ---------------------------------------------------------------- patient app

    @GetMapping("/api/v1/healthcare-consumers/me/patients/{patientId}/abha")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<AbhaLinkService.AbhaSummary> mine(@PathVariable UUID patientId) {
        return ApiResponse.ok(links.summary(tenantOfMine(patientId), patientId));
    }

    @PostMapping("/api/v1/healthcare-consumers/me/patients/{patientId}/abha/link")
    @PreAuthorize("hasAuthority('patient.self.link')")
    public ApiResponse<AbhaLinkService.Review> selfLink(@PathVariable UUID patientId, @Valid @RequestBody ReviewRequest r) {
        AbhaLinkService.Review review = links.selfLink(tenantOfMine(patientId), patientId, r.verificationId());
        boolean linked = review.link() != null && "LINKED".equals(review.link().status());
        return ApiResponse.ok(linked ? "ABHA_LINKED" : "ABHA_SENT_FOR_REVIEW", linked
                ? "Your ABHA is linked to your hospital record."
                : "Your ABHA was verified, but some details differ from the hospital record. The hospital will review it.", review);
    }

    /** The organisation of a patient linked to the signed-in app account; 404 otherwise. */
    private UUID tenantOfMine(UUID patientId) {
        UUID user;
        try {
            user = UUID.fromString(org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication().getName());
        } catch (RuntimeException e) {
            throw new com.tattvamedha.moms.common.exception.ResourceNotFoundException("PATIENT_NOT_FOUND", "Link your hospital record first.");
        }
        return appLinks.patientsOf(user).stream().filter(m -> patientId.equals(m.get("patientId")))
                .map(m -> (UUID) m.get("tenantId")).findFirst()
                .orElseThrow(() -> new com.tattvamedha.moms.common.exception.ResourceNotFoundException("PATIENT_NOT_FOUND",
                        "This patient is not linked to your app. Link your hospital record first."));
    }

    // ---------------------------------------------------------------- internal (integration-service)

    @GetMapping("/api/v1/healthcare-consumers/internal/abha/patients/{patientId}")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Map<String, Object>> linkedIdentity(@PathVariable UUID patientId,
                                                           @RequestHeader(ScopeResolver.TENANT_HEADER) UUID tenantId) {
        return ApiResponse.ok(links.linkedIdentity(tenantId, patientId));
    }

    @PostMapping("/api/v1/healthcare-consumers/internal/abha/match")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<List<Map<String, Object>>> match(@RequestBody MatchRequest r,
                                                        @RequestHeader(ScopeResolver.TENANT_HEADER) UUID tenantId,
                                                        @RequestHeader(value = ScopeResolver.HOSPITAL_HEADER, required = false) UUID hospitalId) {
        return ApiResponse.ok(links.match(tenantId, hospitalId, r.abhaNumber(), r.abhaAddress()));
    }
}
