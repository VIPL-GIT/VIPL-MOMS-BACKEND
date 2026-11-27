package com.tattvamedha.moms.auth.controller;

import com.tattvamedha.moms.auth.dto.request.AssignRoleRequest;
import com.tattvamedha.moms.auth.dto.request.CreatePermissionRequest;
import com.tattvamedha.moms.auth.dto.request.CreateRoleRequest;
import com.tattvamedha.moms.auth.dto.response.ApiMessageResponse;
import com.tattvamedha.moms.auth.dto.response.PermissionResponse;
import com.tattvamedha.moms.auth.dto.response.RoleResponse;
import com.tattvamedha.moms.auth.security.ControllerSecurity;
import com.tattvamedha.moms.auth.service.RbacService;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/rbac")
public class RbacController {
    private static final Logger log = LoggerFactory.getLogger(RbacController.class);
    private final RbacService service;

    public RbacController(RbacService service) {
        this.service = service;
    }

    @PostMapping("/roles")
    @PreAuthorize("hasAuthority('auth.role.create')")
    public ResponseEntity<RoleResponse> createRole(
            @Valid @RequestBody CreateRoleRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createRole(request, ControllerSecurity.actorId(authentication)));
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('auth.role.view')")
    public List<RoleResponse> roles() {
        return service.roles();
    }

    @PostMapping("/permissions")
    @PreAuthorize("hasAuthority('auth.permission.create')")
    public ResponseEntity<PermissionResponse> createPermission(
            @Valid @RequestBody CreatePermissionRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createPermission(
                        request, ControllerSecurity.actorId(authentication)));
    }

    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('auth.permission.view')")
    public List<PermissionResponse> permissions() {
        return service.permissions();
    }

    @PutMapping("/roles/{roleId}/permissions/{permissionId}")
    @PreAuthorize("hasAuthority('auth.role.permission.assign')")
    public ApiMessageResponse addPermission(
            @PathVariable UUID roleId,
            @PathVariable UUID permissionId,
            Authentication authentication) {
        service.addPermissionToRole(
                roleId, permissionId, ControllerSecurity.actorId(authentication));
        log.info("RBAC permission assigned roleId={} permissionId={}",
                roleId, permissionId);
        return new ApiMessageResponse("Permission assigned to role", Instant.now());
    }

    @PostMapping("/users/{userId}/roles")
    @PreAuthorize("hasAnyAuthority('auth.role.assign','auth.role.assign.scoped')")
    public ApiMessageResponse assignRole(
            @PathVariable UUID userId,
            @Valid @RequestBody AssignRoleRequest request,
            Authentication authentication) {
        service.assignRole(
                userId, request, ControllerSecurity.roleAssignmentContext(authentication));
        return new ApiMessageResponse("Role assigned to user", Instant.now());
    }

    @PutMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('auth.role.update')")
    public RoleResponse updateRole(@PathVariable UUID roleId,
            @Valid @RequestBody com.tattvamedha.moms.auth.dto.request.UpdateRoleRequest request,
            Authentication authentication) {
        return service.updateRole(roleId, request, ControllerSecurity.actorId(authentication));
    }

    /** Soft delete: archives a custom role that is no longer assigned to anyone. */
    @DeleteMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('auth.role.delete')")
    public RoleResponse deleteRole(@PathVariable UUID roleId, Authentication authentication) {
        return service.archiveRole(roleId, ControllerSecurity.actorId(authentication));
    }

    @GetMapping("/roles/{roleId}/permissions")
    @PreAuthorize("hasAuthority('auth.role.view')")
    public List<PermissionResponse> rolePermissions(@PathVariable UUID roleId) {
        return service.rolePermissions(roleId);
    }

    @DeleteMapping("/roles/{roleId}/permissions/{permissionId}")
    @PreAuthorize("hasAuthority('auth.role.permission.assign')")
    public ApiMessageResponse removePermission(@PathVariable UUID roleId, @PathVariable UUID permissionId,
            Authentication authentication) {
        service.removePermissionFromRole(roleId, permissionId, ControllerSecurity.actorId(authentication));
        return new ApiMessageResponse("Permission removed from role", Instant.now());
    }

    @GetMapping("/users/{userId}/roles")
    @PreAuthorize("hasAnyAuthority('auth.role.view','hospital.user.read','platform.user.read')")
    public List<com.tattvamedha.moms.auth.dto.response.UserRoleAssignmentResponse> userRoles(@PathVariable UUID userId) {
        return service.userRoles(userId);
    }

    @DeleteMapping("/users/{userId}/roles/{roleId}")
    @PreAuthorize("hasAnyAuthority('auth.role.revoke','auth.role.assign','auth.role.assign.scoped')")
    public ApiMessageResponse revokeRole(@PathVariable UUID userId, @PathVariable UUID roleId,
            @RequestParam @jakarta.validation.constraints.NotBlank String reason,
            Authentication authentication) {
        service.revokeRole(userId, roleId, reason, ControllerSecurity.roleAssignmentContext(authentication));
        return new ApiMessageResponse("Role removed from user", Instant.now());
    }
}
