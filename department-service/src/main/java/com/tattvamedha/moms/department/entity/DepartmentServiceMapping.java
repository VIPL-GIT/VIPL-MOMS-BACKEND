package com.tattvamedha.moms.department.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.UUID;

@Entity
@Table(name = "department_service_mappings", uniqueConstraints = @UniqueConstraint(name = "uk_department_healthcare_service", columnNames = {"department_id", "healthcare_service_id"}))
public class DepartmentServiceMapping extends BaseEntity {
    @Column(name = "department_id", nullable = false)
    private UUID departmentId;
    @Column(name = "healthcare_service_id", nullable = false)
    private UUID healthcareServiceId;
    @Column(name = "service_code", length = 80)
    private String serviceCode;
    @Column(name = "service_name", nullable = false, length = 180)
    private String serviceName;
    @Column(nullable = false)
    private boolean active = true;

    public UUID getDepartmentId() { return departmentId; }
    public void setDepartmentId(UUID departmentId) { this.departmentId = departmentId; }
    public UUID getHealthcareServiceId() { return healthcareServiceId; }
    public void setHealthcareServiceId(UUID healthcareServiceId) { this.healthcareServiceId = healthcareServiceId; }
    public String getServiceCode() { return serviceCode; }
    public void setServiceCode(String serviceCode) { this.serviceCode = serviceCode; }
    public String getServiceName() { return serviceName; }
    public void setServiceName(String serviceName) { this.serviceName = serviceName; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
