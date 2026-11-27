package com.tattvamedha.moms.department.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.UUID;

@Entity
@Table(name = "department_specialties", uniqueConstraints = @UniqueConstraint(name = "uk_department_specialty_code", columnNames = {"department_id", "specialty_code"}))
public class DepartmentSpecialty extends BaseEntity {
    @Column(name = "department_id", nullable = false)
    private UUID departmentId;
    @Column(name = "specialty_code", nullable = false, length = 60)
    private String specialtyCode;
    @Column(name = "specialty_name", nullable = false, length = 180)
    private String specialtyName;
    @Column(length = 500)
    private String description;
    @Column(nullable = false)
    private boolean active = true;

    public UUID getDepartmentId() { return departmentId; }
    public void setDepartmentId(UUID departmentId) { this.departmentId = departmentId; }
    public String getSpecialtyCode() { return specialtyCode; }
    public void setSpecialtyCode(String specialtyCode) { this.specialtyCode = specialtyCode; }
    public String getSpecialtyName() { return specialtyName; }
    public void setSpecialtyName(String specialtyName) { this.specialtyName = specialtyName; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
