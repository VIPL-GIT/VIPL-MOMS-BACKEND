package com.tattvamedha.moms.department.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "department_head_assignments", indexes = @Index(name = "idx_department_head_active", columnList = "department_id,active"))
public class DepartmentHeadAssignment extends BaseEntity {
    @Column(name = "department_id", nullable = false)
    private UUID departmentId;
    @Column(name = "staff_id", nullable = false)
    private UUID staffId;
    @Column(name = "staff_display_name", nullable = false, length = 180)
    private String staffDisplayName;
    @Column(name = "started_on", nullable = false)
    private LocalDate startedOn;
    @Column(name = "ended_on")
    private LocalDate endedOn;
    @Column(nullable = false)
    private boolean active = true;
    @Column(length = 500)
    private String notes;

    public UUID getDepartmentId() { return departmentId; }
    public void setDepartmentId(UUID departmentId) { this.departmentId = departmentId; }
    public UUID getStaffId() { return staffId; }
    public void setStaffId(UUID staffId) { this.staffId = staffId; }
    public String getStaffDisplayName() { return staffDisplayName; }
    public void setStaffDisplayName(String staffDisplayName) { this.staffDisplayName = staffDisplayName; }
    public LocalDate getStartedOn() { return startedOn; }
    public void setStartedOn(LocalDate startedOn) { this.startedOn = startedOn; }
    public LocalDate getEndedOn() { return endedOn; }
    public void setEndedOn(LocalDate endedOn) { this.endedOn = endedOn; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
