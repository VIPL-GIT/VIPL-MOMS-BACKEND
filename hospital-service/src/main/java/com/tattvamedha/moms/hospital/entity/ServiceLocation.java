package com.tattvamedha.moms.hospital.entity;
import com.tattvamedha.moms.hospital.entity.enums.ServiceLocationType;
import jakarta.persistence.*;import java.util.UUID;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_service_locations",uniqueConstraints=@UniqueConstraint(name="uk_hospital_service_location_code",columnNames={"hospital_id","location_code"}))
public class ServiceLocation extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="hospital_id",nullable=false) private Hospital hospital;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="room_id") private Room room;@Column(name="department_id") private UUID departmentId;
 @Column(name="location_code",nullable=false,length=60) private String locationCode;@Column(name="location_name",nullable=false,length=150) private String locationName;
 @Enumerated(EnumType.STRING) @Column(name="location_type",nullable=false,length=40) private ServiceLocationType locationType;
 @Column(length=500) private String description;@Column(nullable=false) private boolean active=true;
}