package com.tattvamedha.moms.hospital.entity;
import com.tattvamedha.moms.hospital.entity.enums.HospitalStatus;
import jakarta.persistence.*;import java.util.UUID;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_status_history",indexes=@Index(name="idx_hospital_status_history",columnList="hospital_id,created_at"))
public class HospitalStatusHistory extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="hospital_id",nullable=false) private Hospital hospital;
 @Enumerated(EnumType.STRING) @Column(name="from_status",length=40) private HospitalStatus fromStatus;
 @Enumerated(EnumType.STRING) @Column(name="to_status",nullable=false,length=40) private HospitalStatus toStatus;
 @Column(nullable=false,length=500) private String reason;@Column(name="changed_by",nullable=false) private UUID changedBy;
}