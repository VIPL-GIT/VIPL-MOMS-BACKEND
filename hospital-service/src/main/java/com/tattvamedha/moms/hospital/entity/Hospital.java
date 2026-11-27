package com.tattvamedha.moms.hospital.entity;
import com.tattvamedha.moms.hospital.entity.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.*;
@Getter @Setter @NoArgsConstructor
@Entity
@Table(name="hospitals",uniqueConstraints=@UniqueConstraint(name="uk_tenant_hospital_code",columnNames={"tenant_id","hospital_code"}),
 indexes={@Index(name="idx_hospital_tenant_status",columnList="tenant_id,status"),@Index(name="idx_hospital_name",columnList="hospital_name")})
public class Hospital extends BaseEntity {
 @Column(name="tenant_id",nullable=false) private UUID tenantId;
 @Column(name="hospital_code",nullable=false,length=50) private String hospitalCode;
 @Column(name="hospital_name",nullable=false,length=200) private String hospitalName;
 @Column(name="legal_name",length=250) private String legalName;
 @Enumerated(EnumType.STRING) @Column(name="hospital_type",nullable=false,length=40) private HospitalType hospitalType;
 @Column(name="registration_number",length=100) private String registrationNumber;
 @Column(name="tax_number",length=100) private String taxNumber;
 @Column(length=200) private String email;
 @Column(length=30) private String mobile;
 @Column(length=300) private String website;
 @Column(name="timezone",nullable=false,length=80) private String timezone="UTC";
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=40) private HospitalStatus status=HospitalStatus.DRAFT;
 @Column(name="opened_on") private java.time.LocalDate openedOn;
 @Column(name="logo_file_id") private UUID logoFileId;
 @Column(name="activated_at") private Instant activatedAt;
 @Column(name="suspended_at") private Instant suspendedAt;
 @Column(name="closed_at") private Instant closedAt;
 @Column(name="archived_at") private Instant archivedAt;
 @Column(nullable=false) private boolean deleted;
}
