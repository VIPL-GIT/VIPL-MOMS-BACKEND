package com.tattvamedha.moms.administration.service;
import com.tattvamedha.moms.administration.entity.*; import com.tattvamedha.moms.administration.repository.StaffAuditLogRepository;
import java.util.UUID; import org.slf4j.MDC; import org.springframework.stereotype.Service;
@Service
public class StaffAuditService {
 private final StaffAuditLogRepository repository; public StaffAuditService(StaffAuditLogRepository repository){this.repository=repository;}
 public void record(Staff staff,UUID actorId,String action,String entityType,UUID entityId,String description){StaffAuditLog a=new StaffAuditLog(); a.setTenantId(staff.getTenantId()); a.setHospitalId(staff.getPrimaryHospitalId()); a.setStaffId(staff.getId()); a.setActorId(actorId); a.setAction(action); a.setEntityType(entityType); a.setEntityId(entityId); a.setDescription(description); a.setCorrelationId(MDC.get("correlationId")); a.setCreatedBy(actorId); repository.save(a);}
}
