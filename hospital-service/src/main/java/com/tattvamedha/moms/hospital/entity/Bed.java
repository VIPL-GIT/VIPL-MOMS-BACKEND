package com.tattvamedha.moms.hospital.entity;
import com.tattvamedha.moms.hospital.entity.enums.BedStatus;
import jakarta.persistence.*;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_beds",uniqueConstraints=@UniqueConstraint(name="uk_room_bed_number",columnNames={"room_id","bed_number"}))
public class Bed extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="room_id",nullable=false) private Room room;
 @Column(name="bed_number",nullable=false,length=50) private String bedNumber;@Column(name="bed_type",length=80) private String bedType;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=30) private BedStatus status=BedStatus.AVAILABLE;
 @Column(name="charge_category",length=80) private String chargeCategory;@Column(nullable=false) private boolean active=true;
}