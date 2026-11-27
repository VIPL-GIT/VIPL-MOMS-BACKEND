package com.tattvamedha.moms.hospital.entity;
import com.tattvamedha.moms.hospital.entity.enums.*;
import jakarta.persistence.*;import java.util.UUID;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_rooms",uniqueConstraints=@UniqueConstraint(name="uk_floor_room_number",columnNames={"floor_id","room_number"}))
public class Room extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="floor_id",nullable=false) private Floor floor;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="wing_id") private Wing wing;
 @Column(name="department_id") private UUID departmentId;@Column(name="room_number",nullable=false,length=50) private String roomNumber;
 @Column(name="room_name",length=150) private String roomName;@Enumerated(EnumType.STRING) @Column(name="room_type",nullable=false,length=40) private RoomType roomType;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=30) private RoomStatus status=RoomStatus.AVAILABLE;
 @Column(name="maximum_occupancy") private Integer maximumOccupancy;@Column(nullable=false) private boolean active=true;
}