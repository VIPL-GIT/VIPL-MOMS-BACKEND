package com.tattvamedha.moms.auth.service.impl;
import com.tattvamedha.moms.auth.entity.enums.AssignmentStatus;
import com.tattvamedha.moms.auth.entity.enums.RoleStatus;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.UserRoleAssignment;
import com.tattvamedha.moms.auth.exception.ConflictException;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.exception.AccessPolicyViolationException;

import com.tattvamedha.moms.auth.dto.request.*;
import com.tattvamedha.moms.auth.dto.response.*;
import com.tattvamedha.moms.auth.entity.*;
import com.tattvamedha.moms.auth.entity.enums.*;
import com.tattvamedha.moms.auth.exception.*;
import com.tattvamedha.moms.auth.mapper.*;
import com.tattvamedha.moms.auth.repository.*;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.security.RoleAssignmentContext;
import com.tattvamedha.moms.auth.service.*;
import java.time.Instant;
import java.util.*;
import org.slf4j.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RbacServiceImpl implements RbacService {
    private static final Logger log = LoggerFactory.getLogger(RbacServiceImpl.class);
    private final RoleRepository roles;
    private final PermissionRepository permissions;
    private final RolePermissionRepository rolePermissions;
    private final UserRoleAssignmentRepository assignments;
    private final UserAccountRepository users;
    private final RoleMapper roleMapper;
    private final PermissionMapper permissionMapper;
    private final SecurityEventService events;
    private final RoleAssignmentPolicyService assignmentPolicy;

    public RbacServiceImpl(RoleRepository roles, PermissionRepository permissions,
            RolePermissionRepository rolePermissions, UserRoleAssignmentRepository assignments,
            UserAccountRepository users, RoleMapper roleMapper, PermissionMapper permissionMapper,
            SecurityEventService events, RoleAssignmentPolicyService assignmentPolicy) {
        this.roles = roles;
        this.permissions = permissions;
        this.rolePermissions = rolePermissions;
        this.assignments = assignments;
        this.users = users;
        this.roleMapper = roleMapper;
        this.permissionMapper = permissionMapper;
        this.events = events;
        this.assignmentPolicy = assignmentPolicy;
    }

    @Override
    @Transactional
    public RoleResponse createRole(CreateRoleRequest request, UUID actorId) {
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        if (roles.existsByCode(code)) throw new ConflictException("Role code already exists");
        Role role = new Role();
        role.setCode(code);
        role.setName(request.name().trim());
        role.setDescription(request.description());
        role.setSystemDefined(false);
        role.setStatus(RoleStatus.ACTIVE);
        role.setCreatedBy(actorId);
        role = roles.save(role);
        events.record(actorId, SecurityEventType.ROLE_CREATED, SecurityEventSeverity.INFO,
                "Role created: " + code, systemMetadata());
        log.info("Role created roleId={} code={} actorId={}", role.getId(), code, actorId);
        return roleMapper.toResponse(role);
    }

    @Override
    @Transactional
    public PermissionResponse createPermission(CreatePermissionRequest request, UUID actorId) {
        String code = request.code().trim().toLowerCase(Locale.ROOT);
        if (permissions.existsByCode(code)) throw new ConflictException("Permission code already exists");
        Permission permission = new Permission();
        permission.setCode(code);
        permission.setModuleCode(request.moduleCode().trim().toUpperCase(Locale.ROOT));
        permission.setResourceCode(request.resourceCode().trim().toLowerCase(Locale.ROOT));
        permission.setActionCode(request.actionCode().trim().toLowerCase(Locale.ROOT));
        permission.setDescription(request.description());
        permission.setStatus(PermissionStatus.ACTIVE);
        permission.setCreatedBy(actorId);
        permission = permissions.save(permission);
        events.record(actorId, SecurityEventType.PERMISSION_CREATED, SecurityEventSeverity.INFO,
                "Permission created: " + code, systemMetadata());
        log.info("Permission created permissionId={} code={} actorId={}", permission.getId(), code, actorId);
        return permissionMapper.toResponse(permission);
    }

    @Override
    @Transactional
    public void addPermissionToRole(UUID roleId, UUID permissionId, UUID actorId) {
        roles.findById(roleId).orElseThrow(() -> new ResourceNotFoundException("Role not found"));
        permissions.findById(permissionId)
                .orElseThrow(() -> new ResourceNotFoundException("Permission not found"));
        if (rolePermissions.existsByRoleIdAndPermissionId(roleId, permissionId)) {
            throw new ConflictException("Permission is already assigned to the role");
        }
        RolePermission link = new RolePermission();
        link.setRoleId(roleId);
        link.setPermissionId(permissionId);
        link.setEffect(PermissionEffect.ALLOW);
        link.setStatus(AssignmentStatus.ACTIVE);
        link.setCreatedBy(actorId);
        rolePermissions.save(link);
        events.record(actorId, SecurityEventType.ROLE_PERMISSION_GRANTED, SecurityEventSeverity.INFO,
                "Permission assigned to role", systemMetadata());
        log.info("Permission assigned roleId={} permissionId={} actorId={}", roleId, permissionId, actorId);
    }

    @Override
    @Transactional
    public void assignRole(UUID userId, AssignRoleRequest request,
            RoleAssignmentContext actor) {
        UserAccount target = users.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Role role = roles.findById(request.roleId())
                .orElseThrow(() -> new ResourceNotFoundException("Role not found"));

        assignmentPolicy.validate(actor, target, role, request);

        // The same role may be held in several hospitals (multi-hospital staff), but only once per scope.
        boolean duplicate = assignments.findAllByUserAccountIdAndRoleIdAndStatus(
                        userId, request.roleId(), AssignmentStatus.ACTIVE).stream()
                .anyMatch(a -> java.util.Objects.equals(a.getOrganizationId(), request.organizationId())
                        && java.util.Objects.equals(a.getHospitalId(), request.hospitalId()));
        if (duplicate) {
            throw new ConflictException("Role is already actively assigned to this user for this scope");
        }
        if (request.effectiveUntil() != null && request.effectiveFrom() != null
                && !request.effectiveUntil().isAfter(request.effectiveFrom())) {
            throw new InvalidRequestException("effectiveUntil must be after effectiveFrom");
        }

        UserRoleAssignment assignment = new UserRoleAssignment();
        assignment.setUserAccountId(userId);
        assignment.setRoleId(request.roleId());
        assignment.setOrganizationId(request.organizationId());
        assignment.setHospitalId(request.hospitalId());
        assignment.setDepartmentId(request.departmentId());
        assignment.setEffectiveFrom(
                request.effectiveFrom() == null ? Instant.now() : request.effectiveFrom());
        assignment.setEffectiveUntil(request.effectiveUntil());
        assignment.setStatus(AssignmentStatus.ACTIVE);
        assignment.setAssignedBy(actor.actorId());
        assignment.setCreatedBy(actor.actorId());
        assignments.save(assignment);

        events.record(userId, SecurityEventType.ROLE_ASSIGNED,
                SecurityEventSeverity.WARNING,
                "Role assigned: " + role.getCode(), systemMetadata());
        log.warn("Role assigned userId={} role={} organizationId={} hospitalId={} actorId={}",
                userId, role.getCode(), request.organizationId(),
                request.hospitalId(), actor.actorId());
    }

    @Override @Transactional(readOnly = true)
    public List<RoleResponse> roles() { return roles.findAll().stream().map(roleMapper::toResponse).toList(); }

    @Override @Transactional(readOnly = true)
    public List<PermissionResponse> permissions() {
        return permissions.findAll().stream().map(permissionMapper::toResponse).toList();
    }

    @Override
    @Transactional
    public RoleResponse updateRole(UUID roleId, com.tattvamedha.moms.auth.dto.request.UpdateRoleRequest request,
                                   UUID actorId) {
        Role role = roles.findById(roleId).orElseThrow(() -> new ResourceNotFoundException("Role not found"));
        if (role.getStatus() == RoleStatus.ARCHIVED) {
            throw new InvalidRequestException("Archived roles cannot be edited");
        }
        if (role.isSystemDefined() && (request.name() != null || request.status() != null)) {
            throw new InvalidRequestException("System roles can only change their description");
        }
        if (request.status() == RoleStatus.ARCHIVED) {
            throw new InvalidRequestException("Use delete to archive a role");
        }
        if (request.name() != null && !request.name().isBlank()) role.setName(request.name().trim());
        if (request.description() != null) role.setDescription(request.description().trim());
        if (request.status() != null) role.setStatus(request.status());
        role.setUpdatedBy(actorId);
        role = roles.save(role);
        events.record(actorId, SecurityEventType.ROLE_UPDATED, SecurityEventSeverity.WARNING,
                "Role updated: " + role.getCode() + " status=" + role.getStatus(), systemMetadata());
        log.warn("Role updated roleId={} code={} status={} actorId={}", roleId, role.getCode(), role.getStatus(), actorId);
        return roleMapper.toResponse(role);
    }

    @Override
    @Transactional
    public RoleResponse archiveRole(UUID roleId, UUID actorId) {
        Role role = roles.findById(roleId).orElseThrow(() -> new ResourceNotFoundException("Role not found"));
        if (role.isSystemDefined()) {
            throw new InvalidRequestException("System roles cannot be deleted. Mark them INACTIVE instead");
        }
        long activeUsers = assignments.countByRoleIdAndStatus(roleId, AssignmentStatus.ACTIVE);
        if (activeUsers > 0) {
            throw new ConflictException("Role is assigned to " + activeUsers
                    + " user(s). Remove it from those users before deleting");
        }
        role.setStatus(RoleStatus.ARCHIVED);
        role.setUpdatedBy(actorId);
        role = roles.save(role);
        events.record(actorId, SecurityEventType.ROLE_ARCHIVED, SecurityEventSeverity.WARNING,
                "Role deleted (archived): " + role.getCode(), systemMetadata());
        log.warn("Role archived roleId={} code={} actorId={}", roleId, role.getCode(), actorId);
        return roleMapper.toResponse(role);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PermissionResponse> rolePermissions(UUID roleId) {
        roles.findById(roleId).orElseThrow(() -> new ResourceNotFoundException("Role not found"));
        List<UUID> ids = rolePermissions.findAllByRoleIdIn(List.of(roleId)).stream()
                .filter(link -> link.getStatus() == AssignmentStatus.ACTIVE)
                .map(link -> link.getPermissionId())
                .toList();
        return ids.isEmpty() ? List.of()
                : permissions.findAllByIdIn(ids).stream().map(permissionMapper::toResponse).toList();
    }

    @Override
    @Transactional
    public void removePermissionFromRole(UUID roleId, UUID permissionId, UUID actorId) {
        Role role = roles.findById(roleId).orElseThrow(() -> new ResourceNotFoundException("Role not found"));
        var link = rolePermissions.findByRoleIdAndPermissionId(roleId, permissionId)
                .filter(item -> item.getStatus() == AssignmentStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Permission is not assigned to the role"));
        link.setStatus(AssignmentStatus.REVOKED);
        link.setUpdatedBy(actorId);
        rolePermissions.save(link);
        events.record(actorId, SecurityEventType.ROLE_PERMISSION_REVOKED, SecurityEventSeverity.WARNING,
                "Permission " + permissionId + " removed from role " + role.getCode(), systemMetadata());
        log.warn("Permission removed roleId={} permissionId={} actorId={}", roleId, permissionId, actorId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<com.tattvamedha.moms.auth.dto.response.UserRoleAssignmentResponse> userRoles(UUID userId) {
        users.findById(userId).orElseThrow(() -> new ResourceNotFoundException("User not found"));
        var list = assignments.findAllByUserAccountId(userId);
        java.util.Map<UUID, Role> byId = new java.util.HashMap<>();
        roles.findAllById(list.stream().map(a -> a.getRoleId()).collect(java.util.stream.Collectors.toSet()))
                .forEach(role -> byId.put(role.getId(), role));
        return list.stream()
                .map(a -> {
                    Role role = byId.get(a.getRoleId());
                    return new com.tattvamedha.moms.auth.dto.response.UserRoleAssignmentResponse(
                            a.getId(), a.getRoleId(), role == null ? null : role.getCode(),
                            role == null ? null : role.getName(), a.getOrganizationId(), a.getHospitalId(),
                            a.getDepartmentId(), a.getStatus(), a.getEffectiveFrom(), a.getEffectiveUntil());
                })
                .toList();
    }

    @Override
    @Transactional
    public void revokeRole(UUID userId, UUID roleId, String reason, RoleAssignmentContext actor) {
        if (reason == null || reason.isBlank()) throw new InvalidRequestException("A reason is required");
        UserAccount target = users.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        Role role = roles.findById(roleId).orElseThrow(() -> new ResourceNotFoundException("Role not found"));
        if (target.isPrimeSuperAdmin()) {
            throw new AccessPolicyViolationException("Roles cannot be removed from the prime super administrator");
        }
        if (userId.equals(actor.actorId())) {
            throw new AccessPolicyViolationException("You cannot remove your own roles");
        }
        if (!actor.primeSuperAdmin()) {
            if (actor.organizationId() != null && !java.util.Objects.equals(actor.organizationId(), target.getOrganizationId())) {
                throw new AccessPolicyViolationException("Target user is outside your tenant scope");
            }
            if (actor.hospitalId() != null && !java.util.Objects.equals(actor.hospitalId(), target.getPrimaryHospitalId())) {
                throw new AccessPolicyViolationException("Target user is outside your hospital scope");
            }
        }
        var active = assignments.findAllByUserAccountIdAndRoleIdAndStatus(userId, roleId, AssignmentStatus.ACTIVE).stream()
                // A hospital-based administrator removes the role only where it was granted for their hospital.
                .filter(a -> actor.primeSuperAdmin() || actor.hospitalId() == null || a.getHospitalId() == null
                        || actor.hospitalId().equals(a.getHospitalId()))
                .toList();
        if (active.isEmpty()) throw new ResourceNotFoundException("Role is not actively assigned to this user");
        Instant now = Instant.now();
        for (UserRoleAssignment assignment : active) {
            assignment.setStatus(AssignmentStatus.REVOKED);
            assignment.setRevokedAt(now);
            assignment.setRevokeReason(reason);
            assignment.setUpdatedBy(actor.actorId());
            assignments.save(assignment);
        }
        events.record(userId, SecurityEventType.ROLE_REVOKED, SecurityEventSeverity.WARNING,
                "Role removed: " + role.getCode() + ". Reason: " + reason, systemMetadata());
        log.warn("Role revoked userId={} role={} actorId={}", userId, role.getCode(), actor.actorId());
    }

    private ClientRequestMetadata systemMetadata() {
        return new ClientRequestMetadata("SYSTEM", null, null, "SYSTEM", null);
    }
}
