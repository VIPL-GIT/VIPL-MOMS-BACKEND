package com.tattvamedha.moms.auth.service.impl;

import com.tattvamedha.moms.auth.entity.enums.AssignmentStatus;
import com.tattvamedha.moms.auth.entity.enums.PermissionEffect;
import com.tattvamedha.moms.auth.entity.enums.PermissionStatus;
import com.tattvamedha.moms.auth.repository.PermissionRepository;
import com.tattvamedha.moms.auth.repository.RolePermissionRepository;
import com.tattvamedha.moms.auth.repository.RoleRepository;
import com.tattvamedha.moms.auth.repository.StaffAuthorityGrantRepository;
import com.tattvamedha.moms.auth.repository.UserRoleAssignmentRepository;
import com.tattvamedha.moms.auth.service.AuthorityService;
import java.time.Instant;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class AuthorityServiceImpl implements AuthorityService {
    private static final Logger log =
            LoggerFactory.getLogger(AuthorityServiceImpl.class);

    private final UserRoleAssignmentRepository assignments;
    private final RolePermissionRepository rolePermissions;
    private final PermissionRepository permissions;
    private final RoleRepository roles;
    private final StaffAuthorityGrantRepository staffAuthorityGrants;

    public AuthorityServiceImpl(
            UserRoleAssignmentRepository assignments,
            RolePermissionRepository rolePermissions,
            PermissionRepository permissions,
            RoleRepository roles,
            StaffAuthorityGrantRepository staffAuthorityGrants) {
        this.assignments = assignments;
        this.rolePermissions = rolePermissions;
        this.permissions = permissions;
        this.roles = roles;
        this.staffAuthorityGrants = staffAuthorityGrants;
    }

    @Override
    public Set<String> resolve(UUID userId) {
        var effectiveAssignments =
                assignments.findAllByUserAccountId(userId).stream()
                        .filter(assignment ->
                                assignment.getStatus()
                                                == AssignmentStatus.ACTIVE
                                        && assignment.isEffective(
                                                Instant.now()))
                        .toList();

        Set<UUID> assignedRoleIds =
                effectiveAssignments.stream()
                        .map(assignment -> assignment.getRoleId())
                        .collect(Collectors.toSet());

        // Inactive or archived (deleted) roles grant nothing.
        Set<UUID> roleIds = new java.util.HashSet<>();
        java.util.List<com.tattvamedha.moms.auth.entity.Role> activeRoles = new java.util.ArrayList<>();
        roles.findAllById(assignedRoleIds).forEach(role -> {
            if (role.getStatus() == com.tattvamedha.moms.auth.entity.enums.RoleStatus.ACTIVE) {
                roleIds.add(role.getId());
                activeRoles.add(role);
            }
        });

        Set<UUID> permissionIds =
                (roleIds.isEmpty() ? java.util.List.<com.tattvamedha.moms.auth.entity.RolePermission>of()
                        : rolePermissions.findAllByRoleIdIn(roleIds)).stream()
                        .filter(rolePermission ->
                                rolePermission.getStatus()
                                                == AssignmentStatus.ACTIVE
                                        && rolePermission.getEffect()
                                                == PermissionEffect.ALLOW)
                        .map(rolePermission ->
                                rolePermission.getPermissionId())
                        .collect(Collectors.toSet());

        TreeSet<String> result = new TreeSet<>();

        activeRoles.forEach(role -> result.add("ROLE_" + role.getCode()));

        permissions.findAllByIdIn(permissionIds).stream()
                .filter(permission ->
                        permission.getStatus()
                                == PermissionStatus.ACTIVE)
                .forEach(permission ->
                        result.add(permission.getCode()));

        staffAuthorityGrants.findAllByUserAccountId(userId).stream()
                .map(grant -> grant.getAuthorityCode())
                .filter(code -> code != null && !code.isBlank())
                .forEach(result::add);

        log.debug(
                "Resolved {} authorities for userId={}",
                result.size(),
                userId);

        return Collections.unmodifiableSet(result);
    }
}
