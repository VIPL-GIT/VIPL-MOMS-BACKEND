package com.tattvamedha.moms.hospital.entity;
import jakarta.persistence.*;import java.time.*;import lombok.*;
@Getter @Setter @NoArgsConstructor @Entity
@Table(name="hospital_operating_hours",uniqueConstraints=@UniqueConstraint(name="uk_hospital_day",columnNames={"hospital_id","day_of_week"}))
public class HospitalOperatingHour extends BaseEntity {
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="hospital_id",nullable=false) private Hospital hospital;
 @Enumerated(EnumType.STRING) @Column(name="day_of_week",nullable=false,length=20) private DayOfWeek dayOfWeek;
 @Column(name="opens_at") private LocalTime opensAt;@Column(name="closes_at") private LocalTime closesAt;
 @Column(name="open_24_hours",nullable=false) private boolean open24Hours;@Column(nullable=false) private boolean closed;
}