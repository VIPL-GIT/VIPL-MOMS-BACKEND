package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.request.AssignRoleRequest;
import com.tattvamedha.moms.auth.dto.request.CreatePermissionRequest;
import com.tattvamedha.moms.auth.dto.request.CreateRoleRequest;
import com.tattvamedha.moms.auth.dto.response.PermissionResponse;
import com.tattvamedha.moms.auth.dto.response.RoleResponse;
import com.tattvamedha.moms.auth.security.RoleAssignmentContext;
import java.util.List;
import java.util.UUID;

public interface RbacService {
    RoleResponse createRole(CreateRoleRequest request, UUID actorId);
    PermissionResponse createPermission(CreatePermissionRequest request, UUID actorId);
    void addPermissionToRole(UUID roleId, UUID permissionId, UUID actorId);
    void assignRole(UUID userId, AssignRoleRequest request, RoleAssignmentContext actor);
    List<RoleResponse> roles();

    RoleResponse updateRole(UUID roleId, com.tattvamedha.moms.auth.dto.request.UpdateRoleRequest request, UUID actorId);

    /** Soft delete: custom roles with no active users are archived and stop granting permissions. */
    RoleResponse archiveRole(UUID roleId, UUID actorId);

    List<PermissionResponse> rolePermissions(UUID roleId);

    void removePermissionFromRole(UUID roleId, UUID permissionId, UUID actorId);

    List<com.tattvamedha.moms.auth.dto.response.UserRoleAssignmentResponse> userRoles(UUID userId);

    void revokeRole(UUID userId, UUID roleId, String reason, RoleAssignmentContext actor);
    List<PermissionResponse> permissions();
}
