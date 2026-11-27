package com.tattvamedha.moms.administration.entity;
import jakarta.persistence.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
@Entity @Table(name="staff_shift_assignments")
public class StaffShiftAssignment extends BaseEntity {
    @Column(name="staff_id",nullable=false) private UUID staffId;
    @Column(name="hospital_id",nullable=false) private UUID hospitalId;
    @Column(name="hospital_name",nullable=false,length=220) private String hospitalName;
    @Column(name="department_id") private UUID departmentId;
    @Column(name="department_name",length=220) private String departmentName;
    @Column(name="shift_name",nullable=false,length=120) private String shiftName;
    @Enumerated(EnumType.STRING) @Column(name="day_of_week",nullable=false,length=20) private DayOfWeek dayOfWeek;
    @Column(name="start_time",nullable=false) private LocalTime startTime;
    @Column(name="end_time",nullable=false) private LocalTime endTime;
    @Column(name="effective_from",nullable=false) private LocalDate effectiveFrom;
    @Column(name="effective_to") private LocalDate effectiveTo;
    @Column(nullable=false) private boolean active=true;
    public UUID getStaffId(){return staffId;} public void setStaffId(UUID v){staffId=v;}
    public UUID getHospitalId(){return hospitalId;} public void setHospitalId(UUID v){hospitalId=v;}
    public String getHospitalName(){return hospitalName;} public void setHospitalName(String v){hospitalName=v;}
    public UUID getDepartmentId(){return departmentId;} public void setDepartmentId(UUID v){departmentId=v;}
    public String getDepartmentName(){return departmentName;} public void setDepartmentName(String v){departmentName=v;}
    public String getShiftName(){return shiftName;} public void setShiftName(String v){shiftName=v;}
    public DayOfWeek getDayOfWeek(){return dayOfWeek;} public void setDayOfWeek(DayOfWeek v){dayOfWeek=v;}
    public LocalTime getStartTime(){return startTime;} public void setStartTime(LocalTime v){startTime=v;}
    public LocalTime getEndTime(){return endTime;} public void setEndTime(LocalTime v){endTime=v;}
    public LocalDate getEffectiveFrom(){return effectiveFrom;} public void setEffectiveFrom(LocalDate v){effectiveFrom=v;}
    public LocalDate getEffectiveTo(){return effectiveTo;} public void setEffectiveTo(LocalDate v){effectiveTo=v;}
    public boolean isActive(){return active;} public void setActive(boolean v){active=v;}
}
