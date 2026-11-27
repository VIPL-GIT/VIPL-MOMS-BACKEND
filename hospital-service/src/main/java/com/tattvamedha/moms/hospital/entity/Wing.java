package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_wings",uniqueConstraints=@UniqueConstraint(name="uk_floor_wing_code",columnNames={"floor_id","wing_code"}))
public class Wing extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="floor_id",nullable=false) private Floor floor;
 @Column(name="wing_code",nullable=false,length=50) private String wingCode;@Column(name="wing_name",nullable=false,length=150) private String wingName;
 @Column(nullable=false) private boolean active=true;
}