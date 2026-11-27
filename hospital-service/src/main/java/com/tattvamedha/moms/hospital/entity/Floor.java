package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_floors",uniqueConstraints=@UniqueConstraint(name="uk_building_floor_code",columnNames={"building_id","floor_code"}))
public class Floor extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="building_id",nullable=false) private Building building;
 @Column(name="floor_code",nullable=false,length=50) private String floorCode;@Column(name="floor_name",nullable=false,length=150) private String floorName;
 @Column(name="floor_number") private Integer floorNumber;@Column(nullable=false) private boolean active=true;
}