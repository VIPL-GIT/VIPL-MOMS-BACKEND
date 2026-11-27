package com.tattvamedha.moms.department.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.UUID;

@Entity
@Table(name = "department_location_mappings", uniqueConstraints = @UniqueConstraint(name = "uk_department_service_location", columnNames = {"department_id", "service_location_id"}))
public class DepartmentLocationMapping extends BaseEntity {
    @Column(name = "department_id", nullable = false)
    private UUID departmentId;
    @Column(name = "service_location_id", nullable = false)
    private UUID serviceLocationId;
    @Column(name = "location_code", length = 80)
    private String locationCode;
    @Column(name = "location_name", nullable = false, length = 180)
    private String locationName;
    @Column(name = "location_type", length = 80)
    private String locationType;
    @Column(nullable = false)
    private boolean active = true;

    public UUID getDepartmentId() { return departmentId; }
    public void setDepartmentId(UUID departmentId) { this.departmentId = departmentId; }
    public UUID getServiceLocationId() { return serviceLocationId; }
    public void setServiceLocationId(UUID serviceLocationId) { this.serviceLocationId = serviceLocationId; }
    public String getLocationCode() { return locationCode; }
    public void setLocationCode(String locationCode) { this.locationCode = locationCode; }
    public String getLocationName() { return locationName; }
    public void setLocationName(String locationName) { this.locationName = locationName; }
    public String getLocationType() { return locationType; }
    public void setLocationType(String locationType) { this.locationType = locationType; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
