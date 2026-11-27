package com.tattvamedha.moms.administration.entity;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.UUID;
@Entity @Table(name="staff_department_assignments")
public class StaffDepartmentAssignment extends BaseEntity {
    @Column(name="staff_id",nullable=false) private UUID staffId;
    @Column(name="hospital_id",nullable=false) private UUID hospitalId;
    @Column(name="hospital_name",nullable=false,length=220) private String hospitalName;
    @Column(name="department_id",nullable=false) private UUID departmentId;
    @Column(name="department_name",nullable=false,length=220) private String departmentName;
    @Column(name="role_title",length=140) private String roleTitle;
    @Column(name="start_date",nullable=false) private LocalDate startDate;
    @Column(name="end_date") private LocalDate endDate;
    @Column(name="primary_assignment",nullable=false) private boolean primaryAssignment;
    @Column(nullable=false) private boolean active=true;
    public UUID getStaffId(){return staffId;} public void setStaffId(UUID v){staffId=v;}
    public UUID getHospitalId(){return hospitalId;} public void setHospitalId(UUID v){hospitalId=v;}
    public String getHospitalName(){return hospitalName;} public void setHospitalName(String v){hospitalName=v;}
    public UUID getDepartmentId(){return departmentId;} public void setDepartmentId(UUID v){departmentId=v;}
    public String getDepartmentName(){return departmentName;} public void setDepartmentName(String v){departmentName=v;}
    public String getRoleTitle(){return roleTitle;} public void setRoleTitle(String v){roleTitle=v;}
    public LocalDate getStartDate(){return startDate;} public void setStartDate(LocalDate v){startDate=v;}
    public LocalDate getEndDate(){return endDate;} public void setEndDate(LocalDate v){endDate=v;}
    public boolean isPrimaryAssignment(){return primaryAssignment;} public void setPrimaryAssignment(boolean v){primaryAssignment=v;}
    public boolean isActive(){return active;} public void setActive(boolean v){active=v;}
}
