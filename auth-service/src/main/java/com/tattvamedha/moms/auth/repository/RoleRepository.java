package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.Role;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, UUID> {
    Optional<Role> findByCodeIgnoreCase(String code);
    boolean existsByCode(String code);
}
