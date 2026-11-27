package com.tattvamedha.moms.tenant.repository;
import com.tattvamedha.moms.tenant.entity.TenantStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TenantStatusHistoryRepository extends JpaRepository<TenantStatusHistory, UUID> {
 List<TenantStatusHistory> findAllByTenantIdOrderByCreatedAtDesc(UUID tenantId);
 org.springframework.data.domain.Page<TenantStatusHistory> findByTenantId(UUID tenantId, org.springframework.data.domain.Pageable pageable);
}