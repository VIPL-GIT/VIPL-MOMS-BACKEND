package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.RolePermission;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Persistence operations for RolePermission. */
public interface RolePermissionRepository extends JpaRepository<RolePermission, UUID> {
    List<RolePermission> findAllByRoleIdIn(Collection<UUID> roleIds);
    boolean existsByRoleIdAndPermissionId(UUID roleId, UUID permissionId);
    java.util.Optional<RolePermission> findByRoleIdAndPermissionId(UUID roleId, UUID permissionId);
}
