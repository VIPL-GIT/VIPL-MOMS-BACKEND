package com.tattvamedha.moms.tenant.repository;
import com.tattvamedha.moms.tenant.entity.TenantContact;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TenantContactRepository extends JpaRepository<TenantContact, UUID> {
 List<TenantContact> findAllByTenantIdOrderByPrimaryContactDescCreatedAtAsc(UUID tenantId);
}