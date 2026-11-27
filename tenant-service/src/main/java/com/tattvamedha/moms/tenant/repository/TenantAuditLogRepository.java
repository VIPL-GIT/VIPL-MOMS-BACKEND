package com.tattvamedha.moms.tenant.repository;
import com.tattvamedha.moms.tenant.entity.TenantAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TenantAuditLogRepository extends JpaRepository<TenantAuditLog, UUID> {
 List<TenantAuditLog> findTop200ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
 org.springframework.data.domain.Page<TenantAuditLog> findByTenantId(UUID tenantId, org.springframework.data.domain.Pageable pageable);
}