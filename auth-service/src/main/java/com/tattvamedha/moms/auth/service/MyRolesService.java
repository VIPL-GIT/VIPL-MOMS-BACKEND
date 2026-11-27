package com.tattvamedha.moms.auth.service;

import com.tattvamedha.moms.auth.dto.response.MyRolesResponse;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.RolePermission;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.UserRoleAssignment;
import com.tattvamedha.moms.auth.entity.enums.AssignmentStatus;
import com.tattvamedha.moms.auth.entity.enums.PermissionEffect;
import com.tattvamedha.moms.auth.entity.enums.RoleStatus;
import com.tattvamedha.moms.auth.repository.RolePermissionRepository;
import com.tattvamedha.moms.auth.repository.RoleRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.repository.UserRoleAssignmentRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists the roles a user holds, ordered from the widest to the narrowest. The same rules as the token's
 * authorities apply, so a role shown here is a role that really grants access.
 */
@Service
public class MyRolesService {

    /** Administrator roles in their order of authority. Any other role ranks below these. */
    private static final Map<String, Integer> ADMIN_RANK = Map.of(
            "PRIME_SUPER_ADMIN", 1000,
            "PLATFORM_ADMIN", 900,
            "TENANT_SUPER_ADMIN", 800,
            "TENANT_ADMIN", 750,
            "HOSPITAL_SUPER_ADMIN", 700,
            "HOSPITAL_ADMIN", 650,
            "DEPARTMENT_ADMIN", 550,
            "DEPARTMENT_HEAD", 540);

    /** Roles every account of a kind receives automatically; they rank below any job role in the same scope. */
    private static final java.util.Set<String> BASELINE_ROLES = java.util.Set.of("STAFF", "CONSUMER", "PATIENT");

    private static final Map<String, Integer> SCOPE_RANK = Map.of(
            "PLATFORM", 400, "TENANT", 300, "HOSPITAL", 200, "DEPARTMENT", 100);

    private final UserAccountRepository users;
    private final UserRoleAssignmentRepository assignments;
    private final RoleRepository roles;
    private final RolePermissionRepository rolePermissions;

    public MyRolesService(UserAccountRepository users, UserRoleAssignmentRepository assignments,
                          RoleRepository roles, RolePermissionRepository rolePermissions) {
        this.users = users;
        this.assignments = assignments;
        this.roles = roles;
        this.rolePermissions = rolePermissions;
    }

    @Transactional(readOnly = true)
    public MyRolesResponse rolesOf(UUID userId) {
        Instant now = Instant.now();
        List<UserRoleAssignment> effective = assignments.findAllByUserAccountId(userId).stream()
                .filter(a -> a.getStatus() == AssignmentStatus.ACTIVE && a.isEffective(now))
                .toList();

        Map<UUID, Role> activeRoles = new HashMap<>();
        roles.findAllById(effective.stream().map(UserRoleAssignment::getRoleId).toList()).forEach(role -> {
            if (role.getStatus() == RoleStatus.ACTIVE) activeRoles.put(role.getId(), role);
        });

        Map<UUID, Integer> permissionCounts = new HashMap<>();
        if (!activeRoles.isEmpty()) {
            for (RolePermission rp : rolePermissions.findAllByRoleIdIn(activeRoles.keySet())) {
                if (rp.getStatus() == AssignmentStatus.ACTIVE && rp.getEffect() == PermissionEffect.ALLOW) {
                    permissionCounts.merge(rp.getRoleId(), 1, Integer::sum);
                }
            }
        }

        // One line per role; when a role is assigned more than once, keep the assignment that started first.
        Map<UUID, MyRolesResponse.Role> byRole = new LinkedHashMap<>();
        effective.stream()
                .filter(a -> activeRoles.containsKey(a.getRoleId()))
                .sorted(Comparator.comparing(UserRoleAssignment::getEffectiveFrom, Comparator.nullsLast(Comparator.naturalOrder())))
                .forEach(a -> byRole.computeIfAbsent(a.getRoleId(), id -> {
                    Role role = activeRoles.get(id);
                    return new MyRolesResponse.Role(role.getCode(), role.getName(), role.getDescription(),
                            scopeOf(role), role.isSystemDefined(), permissionCounts.getOrDefault(id, 0),
                            a.getHospitalId(), a.getDepartmentId(), a.getEffectiveFrom(), a.getEffectiveUntil());
                }));

        List<MyRolesResponse.Role> list = new ArrayList<>(byRole.values());
        UserAccount user = users.findById(userId).orElse(null);
        boolean prime = user != null && user.isPrimeSuperAdmin();
        if (prime && list.stream().noneMatch(r -> "PRIME_SUPER_ADMIN".equals(r.code()))) {
            // The platform owner is marked on the account itself rather than through a role assignment.
            list.add(new MyRolesResponse.Role("PRIME_SUPER_ADMIN", "Prime super admin",
                    "Owner of the whole platform.", "PLATFORM", true, 0, null, null, user.getCreatedAt(), null));
        }
        list.sort(Comparator.comparingInt(MyRolesService::rank).reversed()
                .thenComparing(Comparator.comparingInt(MyRolesResponse.Role::permissionCount).reversed())
                .thenComparing(MyRolesResponse.Role::name, String.CASE_INSENSITIVE_ORDER));
        return new MyRolesResponse(list.isEmpty() ? null : list.get(0), List.copyOf(list));
    }

    private static String scopeOf(Role role) {
        String scope = role.getAssignableScope();
        return scope == null || scope.isBlank() ? "HOSPITAL" : scope.toUpperCase();
    }

    static int rank(MyRolesResponse.Role role) {
        Integer admin = ADMIN_RANK.get(role.code());
        if (admin != null) return admin;
        int scopeRank = SCOPE_RANK.getOrDefault(role.scope(), 0);
        // The basic role every staff member holds must never be shown as their headline role
        // when they also hold a job role (for example a lab technician with fewer permissions).
        return BASELINE_ROLES.contains(role.code()) ? scopeRank - 50 : scopeRank;
    }
}
