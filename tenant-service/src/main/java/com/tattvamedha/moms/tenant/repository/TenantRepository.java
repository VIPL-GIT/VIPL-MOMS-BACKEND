package com.tattvamedha.moms.tenant.repository;
import com.tattvamedha.moms.tenant.entity.Tenant;
import org.springframework.data.jpa.repository.*;
import java.util.*;
public interface TenantRepository extends JpaRepository<Tenant, UUID>, JpaSpecificationExecutor<Tenant> {
 boolean existsByTenantCodeIgnoreCase(String tenantCode);
 Optional<Tenant> findByIdAndDeletedFalse(UUID id);
}