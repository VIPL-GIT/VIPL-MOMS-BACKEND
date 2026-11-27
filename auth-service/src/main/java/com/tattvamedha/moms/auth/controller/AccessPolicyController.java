package com.tattvamedha.moms.auth.controller;

import com.tattvamedha.moms.auth.authz.AccessPolicyService;
import com.tattvamedha.moms.auth.authz.AccessPolicyService.Actor;
import com.tattvamedha.moms.auth.dto.access.AccessDtos.*;
import com.tattvamedha.moms.auth.security.ControllerSecurity;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

/**
 * Settings -> Access & Permissions.
 *
 * <p>Method annotations only check that the caller may use the area at all; which organisation or hospital the
 * caller may view or change is decided in {@link AccessPolicyService} from the caller's own effective access.
 */
@RestController
@RequestMapping("/api/v1/access")
public class AccessPolicyController {

    private static final String VIEW = "hasAnyAuthority('access.policy.view','access.policy.platform.manage',"
            + "'access.policy.tenant.manage','access.policy.hospital.manage')";
    private static final String MANAGE = "hasAnyAuthority('access.policy.platform.manage','access.policy.tenant.manage',"
            + "'access.policy.hospital.manage')";

    private final AccessPolicyService service;

    public AccessPolicyController(AccessPolicyService service) {
        this.service = service;
    }

    // -------------------------------------------------------------- my access (every signed-in user)

    /** Effective permissions of the signed-in user for the selected hospital (or the default context). */
    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public MyAccess me(@RequestParam(required = false) UUID hospitalId,
                       @RequestHeader(value = "X-Hospital-Id", required = false) UUID headerHospital,
                       Authentication authentication) {
        return service.me(actor(authentication), hospitalId != null ? hospitalId : headerHospital);
    }

    @PostMapping("/me/check")
    @PreAuthorize("isAuthenticated()")
    public CheckResponse check(@Valid @RequestBody CheckRequest request, Authentication authentication) {
        return service.check(actor(authentication), request);
    }

    // -------------------------------------------------------------- catalogue

    @GetMapping("/modules")
    @PreAuthorize(VIEW + " or hasAuthority('auth.permission.view')")
    public List<ModuleView> modules() {
        return service.modules();
    }

    @GetMapping("/permissions")
    @PreAuthorize(VIEW + " or hasAuthority('auth.permission.view')")
    public List<PermissionView> permissions(@RequestParam(required = false) String module,
                                            @RequestParam(required = false) String submodule,
                                            @RequestParam(required = false) String search,
                                            @RequestParam(required = false) String scope) {
        return service.permissions(module, submodule, search, scope);
    }

    @GetMapping("/permissions/{code}")
    @PreAuthorize(VIEW + " or hasAuthority('auth.permission.view')")
    public PermissionView permission(@PathVariable String code) {
        return service.permission(code);
    }

    // -------------------------------------------------------------- roles

    @GetMapping("/roles")
    @PreAuthorize(VIEW + " or hasAuthority('auth.role.view')")
    public List<RoleView> roles(@RequestParam(required = false) UUID tenantId,
                                @RequestParam(required = false) String search, Authentication authentication) {
        return service.roles(actor(authentication), tenantId, search);
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    // Organisation administrators need role creation; hospital administrators create roles of their own hospital
    // (checked in the service, together with administration levels).
    @PreAuthorize(MANAGE)
    public RoleView createRole(@Valid @RequestBody CreateTenantRoleRequest request, Authentication authentication) {
        return service.createRole(actor(authentication), request);
    }

    // -------------------------------------------------------------- role policies

    @GetMapping("/policy")
    @PreAuthorize(VIEW)
    public RolePolicy policy(@RequestParam(required = false) UUID roleId, @RequestParam String scope,
                             @RequestParam(required = false) UUID tenantId,
                             @RequestParam(required = false) UUID hospitalId, Authentication authentication) {
        return service.policy(actor(authentication), roleId, scope, tenantId, hospitalId);
    }

    @PostMapping("/policy/preview")
    @PreAuthorize(MANAGE)
    public PolicyPreview preview(@Valid @RequestBody PolicyUpdateRequest request, Authentication authentication) {
        return service.preview(actor(authentication), request);
    }

    @PutMapping("/policy")
    @PreAuthorize(MANAGE)
    public PolicyUpdateResult update(@Valid @RequestBody PolicyUpdateRequest request, Authentication authentication) {
        return service.update(actor(authentication), request);
    }

    @PostMapping("/policy/reset")
    @PreAuthorize(MANAGE)
    public PolicyUpdateResult reset(@Valid @RequestBody ResetRequest request, Authentication authentication) {
        return service.reset(actor(authentication), request);
    }

    // -------------------------------------------------------------- delegation

    @GetMapping("/delegation")
    @PreAuthorize(VIEW)
    public List<DelegationRuleView> delegation(@RequestParam(required = false) UUID tenantId,
                                               Authentication authentication) {
        return service.delegation(actor(authentication), tenantId);
    }

    @PutMapping("/delegation")
    @PreAuthorize("hasAnyAuthority('access.policy.platform.manage','access.policy.tenant.manage')")
    public PolicyUpdateResult updateDelegation(@Valid @RequestBody DelegationUpdateRequest request,
                                               Authentication authentication) {
        return service.updateDelegation(actor(authentication), request);
    }

    // -------------------------------------------------------------- history and user access

    @GetMapping("/history")
    @PreAuthorize("hasAnyAuthority('access.policy.audit.read','access.policy.platform.manage')")
    public AuditPage history(@RequestParam(required = false) UUID tenantId,
                             @RequestParam(required = false) UUID hospitalId,
                             @RequestParam(required = false) UUID roleId,
                             @RequestParam(required = false) String permission,
                             @RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "20") int size, Authentication authentication) {
        return service.history(actor(authentication), tenantId, hospitalId, roleId, permission, page, size);
    }

    @GetMapping("/users/{userId}/effective")
    @PreAuthorize(VIEW)
    public UserEffective userEffective(@PathVariable UUID userId, @RequestParam(required = false) UUID hospitalId,
                                       Authentication authentication) {
        return service.userEffective(actor(authentication), userId, hospitalId);
    }

    private static Actor actor(Authentication authentication) {
        boolean prime = authentication instanceof JwtAuthenticationToken jwt
                && Boolean.TRUE.equals(jwt.getToken().getClaimAsBoolean("primeSuperAdmin"));
        return new Actor(ControllerSecurity.actorId(authentication), prime);
    }
}
