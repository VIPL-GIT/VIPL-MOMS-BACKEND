package com.tattvamedha.moms.tenant.service;
import com.tattvamedha.moms.tenant.entity.TenantAuditLog;
import com.tattvamedha.moms.tenant.repository.TenantAuditLogRepository;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
@Service
public class TenantAuditService {
 private final TenantAuditLogRepository repository;
 public TenantAuditService(TenantAuditLogRepository repository) { this.repository=repository; }
 public void record(UUID tenantId, UUID actorId, String action, String entityType,
                    UUID entityId, String description) {
  TenantAuditLog log = new TenantAuditLog();
  log.setTenantId(tenantId); log.setActorId(actorId); log.setAction(action);
  log.setEntityType(entityType); log.setEntityId(entityId); log.setDescription(description);
  log.setCorrelationId(MDC.get("correlationId")); log.setCreatedBy(actorId);
  repository.save(log);
 }
}
