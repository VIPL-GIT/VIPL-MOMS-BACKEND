package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;import java.util.UUID;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_audit_logs",indexes=@Index(name="idx_hospital_audit",columnList="hospital_id,created_at"))
public class HospitalAuditLog extends BaseEntity {
 @Column(name="tenant_id",nullable=false) private UUID tenantId;@Column(name="hospital_id",nullable=false) private UUID hospitalId;
 @Column(name="actor_id",nullable=false) private UUID actorId;@Column(nullable=false,length=100) private String action;
 @Column(name="entity_type",nullable=false,length=100) private String entityType;@Column(name="entity_id") private UUID entityId;
 @Column(length=1000) private String description;@Column(name="correlation_id",length=100) private String correlationId;
}