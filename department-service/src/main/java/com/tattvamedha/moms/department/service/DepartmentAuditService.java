package com.tattvamedha.moms.department.service;

import com.tattvamedha.moms.department.entity.Department;
import com.tattvamedha.moms.department.entity.DepartmentAuditLog;
import com.tattvamedha.moms.department.repository.DepartmentAuditLogRepository;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

@Service
public class DepartmentAuditService {
    private final DepartmentAuditLogRepository audits;
    public DepartmentAuditService(DepartmentAuditLogRepository audits) { this.audits = audits; }
    public void record(Department department, UUID actorId, String action, String entityType, UUID entityId, String description) {
        DepartmentAuditLog log = new DepartmentAuditLog();
        log.setTenantId(department.getTenantId());
        log.setHospitalId(department.getHospitalId());
        log.setDepartmentId(department.getId());
        log.setActorId(actorId);
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setDescription(description);
        log.setCorrelationId(MDC.get("correlationId"));
        log.setCreatedBy(actorId);
        audits.save(log);
    }
}
