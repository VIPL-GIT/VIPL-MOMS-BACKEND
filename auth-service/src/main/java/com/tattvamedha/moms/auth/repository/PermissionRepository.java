package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.Permission;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PermissionRepository extends JpaRepository<Permission, UUID> {
    Optional<Permission> findByCodeIgnoreCase(String code);
    List<Permission> findAllByIdIn(Collection<UUID> ids);
    boolean existsByCode(String code);
}
