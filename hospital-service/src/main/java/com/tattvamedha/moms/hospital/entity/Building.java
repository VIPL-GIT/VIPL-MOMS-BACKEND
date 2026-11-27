package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_buildings",uniqueConstraints=@UniqueConstraint(name="uk_campus_building_code",columnNames={"campus_id","building_code"}))
public class Building extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="campus_id",nullable=false) private Campus campus;
 @Column(name="building_code",nullable=false,length=50) private String buildingCode;@Column(name="building_name",nullable=false,length=150) private String buildingName;
 @Column(name="number_of_floors") private Integer numberOfFloors;@Column(length=500) private String description;@Column(nullable=false) private boolean active=true;
}