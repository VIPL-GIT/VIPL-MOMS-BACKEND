package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_campuses",uniqueConstraints=@UniqueConstraint(name="uk_hospital_campus_code",columnNames={"hospital_id","campus_code"}))
public class Campus extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="hospital_id",nullable=false) private Hospital hospital;
 @Column(name="campus_code",nullable=false,length=50) private String campusCode;@Column(name="campus_name",nullable=false,length=150) private String campusName;
 @Column(length=500) private String description;@Column(nullable=false) private boolean mainCampus;@Column(nullable=false) private boolean active=true;
}