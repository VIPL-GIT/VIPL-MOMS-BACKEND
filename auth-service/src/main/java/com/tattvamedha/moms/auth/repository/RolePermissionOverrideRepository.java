package com.tattvamedha.moms.auth.repository;

import com.tattvamedha.moms.auth.entity.RolePermissionOverride;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RolePermissionOverrideRepository extends JpaRepository<RolePermissionOverride, UUID> {

    @Query("select o from RolePermissionOverride o where o.tenantId = :tenantId and o.hospitalId is null")
    List<RolePermissionOverride> findTenantLevel(UUID tenantId);

    List<RolePermissionOverride> findAllByTenantIdAndHospitalId(UUID tenantId, UUID hospitalId);
}
