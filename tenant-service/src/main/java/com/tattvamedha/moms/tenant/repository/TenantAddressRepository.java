package com.tattvamedha.moms.tenant.repository;
import com.tattvamedha.moms.tenant.entity.TenantAddress;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TenantAddressRepository extends JpaRepository<TenantAddress, UUID> {
 List<TenantAddress> findAllByTenantIdOrderByPrimaryAddressDescCreatedAtAsc(UUID tenantId);
}