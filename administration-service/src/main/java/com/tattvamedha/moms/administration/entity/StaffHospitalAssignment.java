package com.tattvamedha.moms.administration.entity;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.UUID;
@Entity @Table(name="staff_hospital_assignments")
public class StaffHospitalAssignment extends BaseEntity {
    @Column(name="staff_id",nullable=false) private UUID staffId;
    @Column(name="tenant_id",nullable=false) private UUID tenantId;
    @Column(name="hospital_id",nullable=false) private UUID hospitalId;
    @Column(name="hospital_name",nullable=false,length=220) private String hospitalName;
    @Column(name="assignment_role",length=120) private String assignmentRole;
    @Column(length=120) private String designation;
    @Column(name="start_date",nullable=false) private LocalDate startDate;
    @Column(name="end_date") private LocalDate endDate;
    @Column(name="primary_assignment",nullable=false) private boolean primaryAssignment;
    @Column(nullable=false) private boolean active=true;
    public UUID getStaffId(){return staffId;} public void setStaffId(UUID v){staffId=v;}
    public UUID getTenantId(){return tenantId;} public void setTenantId(UUID v){tenantId=v;}
    public UUID getHospitalId(){return hospitalId;} public void setHospitalId(UUID v){hospitalId=v;}
    public String getHospitalName(){return hospitalName;} public void setHospitalName(String v){hospitalName=v;}
    public String getAssignmentRole(){return assignmentRole;} public void setAssignmentRole(String v){assignmentRole=v;}
    public String getDesignation(){return designation;} public void setDesignation(String v){designation=v;}
    public LocalDate getStartDate(){return startDate;} public void setStartDate(LocalDate v){startDate=v;}
    public LocalDate getEndDate(){return endDate;} public void setEndDate(LocalDate v){endDate=v;}
    public boolean isPrimaryAssignment(){return primaryAssignment;} public void setPrimaryAssignment(boolean v){primaryAssignment=v;}
    public boolean isActive(){return active;} public void setActive(boolean v){active=v;}
}
