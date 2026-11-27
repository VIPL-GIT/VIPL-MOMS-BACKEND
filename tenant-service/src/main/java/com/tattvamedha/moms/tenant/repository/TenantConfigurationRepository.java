package com.tattvamedha.moms.tenant.repository;
import com.tattvamedha.moms.tenant.entity.TenantConfiguration;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TenantConfigurationRepository extends JpaRepository<TenantConfiguration, UUID> {
 List<TenantConfiguration> findAllByTenantIdOrderByConfigKeyAsc(UUID tenantId);
 Optional<TenantConfiguration> findByTenantIdAndConfigKeyIgnoreCase(UUID tenantId, String configKey);
}