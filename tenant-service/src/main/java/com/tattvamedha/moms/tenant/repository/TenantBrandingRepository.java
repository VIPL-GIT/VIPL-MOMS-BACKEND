package com.tattvamedha.moms.tenant.repository;
import com.tattvamedha.moms.tenant.entity.TenantBranding;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TenantBrandingRepository extends JpaRepository<TenantBranding, UUID> {
 Optional<TenantBranding> findByTenantId(UUID tenantId);
}