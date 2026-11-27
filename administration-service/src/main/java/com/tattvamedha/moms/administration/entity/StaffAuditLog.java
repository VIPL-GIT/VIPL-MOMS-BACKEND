package com.tattvamedha.moms.administration.entity;
import jakarta.persistence.*;
import java.util.UUID;
@Entity @Table(name="staff_audit_logs")
public class StaffAuditLog extends BaseEntity {
    @Column(name="tenant_id",nullable=false) private UUID tenantId;
    @Column(name="hospital_id") private UUID hospitalId;
    @Column(name="staff_id",nullable=false) private UUID staffId;
    @Column(name="actor_id",nullable=false) private UUID actorId;
    @Column(nullable=false,length=100) private String action;
    @Column(name="entity_type",nullable=false,length=100) private String entityType;
    @Column(name="entity_id") private UUID entityId;
    @Column(length=1000) private String description;
    @Column(name="correlation_id",length=100) private String correlationId;
    public UUID getTenantId(){return tenantId;} public void setTenantId(UUID v){tenantId=v;}
    public UUID getHospitalId(){return hospitalId;} public void setHospitalId(UUID v){hospitalId=v;}
    public UUID getStaffId(){return staffId;} public void setStaffId(UUID v){staffId=v;}
    public UUID getActorId(){return actorId;} public void setActorId(UUID v){actorId=v;}
    public String getAction(){return action;} public void setAction(String v){action=v;}
    public String getEntityType(){return entityType;} public void setEntityType(String v){entityType=v;}
    public UUID getEntityId(){return entityId;} public void setEntityId(UUID v){entityId=v;}
    public String getDescription(){return description;} public void setDescription(String v){description=v;}
    public String getCorrelationId(){return correlationId;} public void setCorrelationId(String v){correlationId=v;}
}
