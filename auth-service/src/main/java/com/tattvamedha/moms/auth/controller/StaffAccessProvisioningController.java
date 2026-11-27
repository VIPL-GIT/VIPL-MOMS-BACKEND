package com.tattvamedha.moms.auth.controller;

import com.tattvamedha.moms.auth.dto.request.ReplaceStaffAuthoritiesRequest;
import com.tattvamedha.moms.auth.dto.request.StaffAccessProvisioningRequest;
import com.tattvamedha.moms.auth.dto.request.StaffAuthorityGrantRequest;
import com.tattvamedha.moms.auth.dto.request.StaffAccessStateRequest;
import com.tattvamedha.moms.auth.dto.request.UpdateStaffDisplayNameRequest;
import com.tattvamedha.moms.auth.dto.response.ApiMessageResponse;
import com.tattvamedha.moms.auth.dto.response.StaffAccessProvisioningResponse;
import com.tattvamedha.moms.auth.dto.response.StaffAuthorityGrantResponse;
import com.tattvamedha.moms.auth.dto.response.StaffIdentityResponse;
import com.tattvamedha.moms.auth.security.AdministrationInternalTokenValidator;
import com.tattvamedha.moms.auth.security.ClientRequestMetadataResolver;
import com.tattvamedha.moms.auth.service.StaffAccessProvisioningService;
import com.tattvamedha.moms.auth.service.StaffAuthorityGrantService;
import com.tattvamedha.moms.auth.service.StaffIdentityService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal Administration Service integration.
 *
 * <p>These endpoints do not create public self-registration for doctors,
 * nurses or other staff. A hospital/tenant administrator must create and
 * authorize the staff record first in Administration Service.</p>
 */
@RestController
@RequestMapping("/api/v1/admin/staff-access")
public class StaffAccessProvisioningController {

    private static final String INTERNAL_TOKEN_HEADER =
            "X-Internal-Service-Token";

    private final AdministrationInternalTokenValidator tokenValidator;
    private final ClientRequestMetadataResolver metadataResolver;
    private final StaffAccessProvisioningService service;
    private final StaffAuthorityGrantService authorityService;
    private final StaffIdentityService identityService;

    public StaffAccessProvisioningController(
            AdministrationInternalTokenValidator tokenValidator,
            ClientRequestMetadataResolver metadataResolver,
            StaffAccessProvisioningService service,
            StaffAuthorityGrantService authorityService,
            StaffIdentityService identityService) {
        this.tokenValidator = tokenValidator;
        this.metadataResolver = metadataResolver;
        this.service = service;
        this.authorityService = authorityService;
        this.identityService = identityService;
    }

    @PostMapping("/provision")
    public StaffAccessProvisioningResponse provision(
            @RequestHeader(
                    value = INTERNAL_TOKEN_HEADER,
                    required = false)
            String internalToken,
            @Valid @RequestBody StaffAccessProvisioningRequest request,
            HttpServletRequest servletRequest) {
        tokenValidator.validate(internalToken);
        return service.provision(
                request,
                metadataResolver.resolve(servletRequest));
    }

    @PostMapping("/suspend")
    public ResponseEntity<ApiMessageResponse> suspend(
            @RequestHeader(
                    value = INTERNAL_TOKEN_HEADER,
                    required = false)
            String internalToken,
            @Valid @RequestBody StaffAccessStateRequest request,
            HttpServletRequest servletRequest) {
        tokenValidator.validate(internalToken);
        service.suspend(
                request,
                metadataResolver.resolve(servletRequest));
        return ResponseEntity.ok(
                new ApiMessageResponse(
                        "Staff authentication access suspended",
                        Instant.now()));
    }

    @PostMapping("/revoke")
    public ResponseEntity<ApiMessageResponse> revoke(
            @RequestHeader(
                    value = INTERNAL_TOKEN_HEADER,
                    required = false)
            String internalToken,
            @Valid @RequestBody StaffAccessStateRequest request,
            HttpServletRequest servletRequest) {
        tokenValidator.validate(internalToken);
        service.revoke(
                request,
                metadataResolver.resolve(servletRequest));
        return ResponseEntity.ok(
                new ApiMessageResponse(
                        "Staff authentication access revoked",
                        Instant.now()));
    }
    /** Read all fine-grained module/action authorities for one Administration-managed staff account. */
    @GetMapping("/staff/{staffId}/authorities")
    public List<StaffAuthorityGrantResponse> authorities(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String internalToken,
            @PathVariable UUID staffId) {
        tokenValidator.validate(internalToken);
        return authorityService.list(staffId);
    }

    /** Create one direct staff module/action authority, for example department.read. */
    @PostMapping("/staff/{staffId}/authorities")
    public ResponseEntity<StaffAuthorityGrantResponse> createAuthority(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String internalToken,
            @PathVariable UUID staffId,
            @Valid @RequestBody StaffAuthorityGrantRequest request,
            HttpServletRequest servletRequest) {
        tokenValidator.validate(internalToken);
        return ResponseEntity.status(HttpStatus.CREATED).body(
                authorityService.create(staffId, request, metadataResolver.resolve(servletRequest)));
    }

    /** Update a direct authority grant. Existing sessions are revoked so stale JWT claims cannot survive. */
    @PutMapping("/staff/{staffId}/authorities/{grantId}")
    public StaffAuthorityGrantResponse updateAuthority(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String internalToken,
            @PathVariable UUID staffId,
            @PathVariable UUID grantId,
            @Valid @RequestBody StaffAuthorityGrantRequest request,
            HttpServletRequest servletRequest) {
        tokenValidator.validate(internalToken);
        return authorityService.update(
                staffId, grantId, request, metadataResolver.resolve(servletRequest));
    }

    /** Delete one direct authority grant. */
    @DeleteMapping("/staff/{staffId}/authorities/{grantId}")
    public ResponseEntity<ApiMessageResponse> deleteAuthority(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String internalToken,
            @PathVariable UUID staffId,
            @PathVariable UUID grantId,
            HttpServletRequest servletRequest) {
        tokenValidator.validate(internalToken);
        authorityService.delete(
                staffId, grantId, metadataResolver.resolve(servletRequest));
        return ResponseEntity.ok(new ApiMessageResponse("Staff authority deleted", Instant.now()));
    }

    /** Replace the complete authority set. This is the preferred Administration Service synchronization API. */
    @PutMapping("/staff/{staffId}/authorities")
    public List<StaffAuthorityGrantResponse> replaceAuthorities(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String internalToken,
            @PathVariable UUID staffId,
            @Valid @RequestBody ReplaceStaffAuthoritiesRequest request,
            HttpServletRequest servletRequest) {
        tokenValidator.validate(internalToken);
        return authorityService.replace(
                staffId, request, metadataResolver.resolve(servletRequest));
    }

    /** Returns the verified Auth-owned login identity for Administration profile synchronization. */
    @GetMapping("/staff/{staffId}/identity")
    public StaffIdentityResponse staffIdentity(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String internalToken,
            @PathVariable UUID staffId) {
        tokenValidator.validate(internalToken);
        return identityService.get(staffId);
    }

    /** Synchronizes only the non-security display name from Administration. */
    @PutMapping("/staff/{staffId}/display-name")
    public StaffIdentityResponse updateDisplayName(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String internalToken,
            @PathVariable UUID staffId,
            @Valid @RequestBody UpdateStaffDisplayNameRequest request,
            HttpServletRequest servletRequest) {
        tokenValidator.validate(internalToken);
        return identityService.updateDisplayName(
                staffId, request.displayName(), metadataResolver.resolve(servletRequest));
    }

}
