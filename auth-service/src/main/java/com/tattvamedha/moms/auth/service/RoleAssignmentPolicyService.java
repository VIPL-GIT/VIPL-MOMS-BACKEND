package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.exception.AccessPolicyViolationException;

import com.tattvamedha.moms.auth.dto.request.AssignRoleRequest;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.exception.InvalidRequestException;
import com.tattvamedha.moms.auth.security.RoleAssignmentContext;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Enforces platform, tenant and hospital role-assignment boundaries.
 *
 * <p>Prime Super Admin can assign all valid roles. A Tenant Super Admin can
 * assign only hospital-operational roles inside the tenant contained in the
 * authenticated JWT. Hospital Admin cannot create branches or delegate
 * administrative roles.
 */
@Service
public class RoleAssignmentPolicyService {
    /** Administration levels (set by Spring; unit tests that build this class by hand leave it unset). */
    private com.tattvamedha.moms.auth.authz.RoleLevels levels;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setRoleLevels(com.tattvamedha.moms.auth.authz.RoleLevels levels) {
        this.levels = levels;
    }

    private static final Set<String> TENANT_ASSIGNABLE_ROLES = Set.of(
            "HOSPITAL_ADMIN",
            "HOSPITAL_SUPER_ADMIN",
            "STAFF");

    public void validate(RoleAssignmentContext actor, UserAccount target,
            Role role, AssignRoleRequest request) {
        validateRoleScope(role.getCode(), request);
        validateRoleOwner(role, request);

        if (!actor.primeSuperAdmin() && Objects.equals(actor.actorId(), target.getId())) {
            throw new AccessPolicyViolationException("You cannot assign roles to yourself.");
        }
        if ("PLATFORM".equals(role.getAssignableScope()) && !actor.primeSuperAdmin()) {
            throw new AccessPolicyViolationException(
                    "This role can only be assigned by the Platform Administrator.");
        }
        if (!actor.primeSuperAdmin() && levels != null
                && role.getAdminLevel() >= levels.actorLevel(actor.actorId())) {
            throw new AccessPolicyViolationException("You cannot assign a role at or above your administration level.");
        }
        if (actor.primeSuperAdmin() || actor.hasAuthority("auth.role.assign")) {
            return;
        }

        if (!actor.hasAuthority("auth.role.assign.scoped")) {
            throw new InvalidRequestException("You are not authorized to assign roles");
        }
        if (actor.organizationId() == null) {
            throw new InvalidRequestException("Tenant-scoped administrator has no organization scope");
        }
        boolean tenantOwnedRole = role.getOwnerTenantId() != null
                && role.getOwnerTenantId().equals(actor.organizationId());
        if (!TENANT_ASSIGNABLE_ROLES.contains(role.getCode()) && !tenantOwnedRole) {
            throw new InvalidRequestException(
                    "Tenant administrators cannot assign role " + role.getCode());
        }
        if (!Objects.equals(actor.organizationId(), request.organizationId())) {
            throw new InvalidRequestException("Role assignment must remain inside your tenant");
        }
        if (target.getOrganizationId() != null
                && !Objects.equals(target.getOrganizationId(), actor.organizationId())) {
            throw new InvalidRequestException("Target user belongs to another tenant");
        }
        if (request.hospitalId() == null && !"STAFF".equals(role.getCode())) {
            throw new InvalidRequestException("Hospital-scoped role requires hospitalId");
        }
        // A hospital-based administrator can only grant roles inside their own hospital.
        if (actor.hospitalId() != null && !Objects.equals(actor.hospitalId(), request.hospitalId())) {
            throw new AccessPolicyViolationException("You can only assign roles within your hospital.");
        }
    }

    /** Roles owned by an organisation or hospital can only be assigned inside it. */
    private void validateRoleOwner(Role role, AssignRoleRequest request) {
        if (role.getOwnerTenantId() != null && !role.getOwnerTenantId().equals(request.organizationId())) {
            throw new InvalidRequestException("This role belongs to another organisation.");
        }
        if (role.getOwnerHospitalId() != null && !role.getOwnerHospitalId().equals(request.hospitalId())) {
            throw new InvalidRequestException("This role belongs to another hospital.");
        }
    }

    private void validateRoleScope(String roleCode, AssignRoleRequest request) {
        switch (roleCode) {
            case "PLATFORM_ADMIN" -> {
                if (request.organizationId() != null || request.hospitalId() != null
                        || request.departmentId() != null) {
                    throw new InvalidRequestException("Platform Administrator must be unscoped");
                }
            }
            case "TENANT_SUPER_ADMIN" -> {
                if (request.organizationId() == null) {
                    throw new InvalidRequestException("Tenant Super Admin requires organizationId");
                }
                if (request.hospitalId() != null || request.departmentId() != null) {
                    throw new InvalidRequestException(
                            "Tenant Super Admin must be tenant-scoped, not hospital-scoped");
                }
            }
            case "HOSPITAL_ADMIN", "HOSPITAL_SUPER_ADMIN" -> {
                if (request.organizationId() == null || request.hospitalId() == null) {
                    throw new InvalidRequestException(
                            roleCode + " requires organizationId and hospitalId");
                }
            }
            default -> {
                if (request.hospitalId() != null && request.organizationId() == null) {
                    throw new InvalidRequestException(
                            "Hospital scope cannot be supplied without organizationId");
                }
            }
        }
    }
}
