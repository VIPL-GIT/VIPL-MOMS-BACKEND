package com.tattvamedha.moms.department.entity;

import com.tattvamedha.moms.department.entity.enums.DepartmentStatus;
import com.tattvamedha.moms.department.entity.enums.DepartmentType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.UUID;

@Entity
@Table(
    name = "departments",
    uniqueConstraints = @UniqueConstraint(name = "uk_department_hospital_code", columnNames = {"hospital_id", "department_code"}),
    indexes = {
        @Index(name = "idx_department_tenant_hospital", columnList = "tenant_id,hospital_id"),
        @Index(name = "idx_department_parent", columnList = "parent_department_id"),
        @Index(name = "idx_department_status", columnList = "status")
    }
)
public class Department extends BaseEntity {
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "hospital_id", nullable = false)
    private UUID hospitalId;
    @Column(name = "parent_department_id")
    private UUID parentDepartmentId;
    @Column(name = "department_code", nullable = false, length = 60)
    private String departmentCode;
    @Column(name = "department_name", nullable = false, length = 180)
    private String departmentName;
    @Column(name = "short_name", length = 80)
    private String shortName;
    @Enumerated(EnumType.STRING)
    @Column(name = "department_type", nullable = false, length = 40)
    private DepartmentType departmentType;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DepartmentStatus status = DepartmentStatus.DRAFT;
    @Column(length = 1000)
    private String description;
    @Column(length = 200)
    private String email;
    @Column(length = 30)
    private String phone;
    @Column(name = "cost_center_code", length = 80)
    private String costCenterCode;
    @Column(name = "head_staff_id")
    private UUID headStaffId;
    @Column(name = "head_staff_display_name", length = 180)
    private String headStaffDisplayName;
    /** Picture of the department or facility in the central file store; null when none. */
    @Column(name = "image_file_id")
    private UUID imageFileId;
    @Column(nullable = false)
    private boolean deleted;

    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public UUID getHospitalId() { return hospitalId; }
    public void setHospitalId(UUID hospitalId) { this.hospitalId = hospitalId; }
    public UUID getParentDepartmentId() { return parentDepartmentId; }
    public void setParentDepartmentId(UUID parentDepartmentId) { this.parentDepartmentId = parentDepartmentId; }
    public String getDepartmentCode() { return departmentCode; }
    public void setDepartmentCode(String departmentCode) { this.departmentCode = departmentCode; }
    public String getDepartmentName() { return departmentName; }
    public void setDepartmentName(String departmentName) { this.departmentName = departmentName; }
    public String getShortName() { return shortName; }
    public void setShortName(String shortName) { this.shortName = shortName; }
    public DepartmentType getDepartmentType() { return departmentType; }
    public void setDepartmentType(DepartmentType departmentType) { this.departmentType = departmentType; }
    public DepartmentStatus getStatus() { return status; }
    public void setStatus(DepartmentStatus status) { this.status = status; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getCostCenterCode() { return costCenterCode; }
    public void setCostCenterCode(String costCenterCode) { this.costCenterCode = costCenterCode; }
    public UUID getHeadStaffId() { return headStaffId; }
    public void setHeadStaffId(UUID headStaffId) { this.headStaffId = headStaffId; }
    public String getHeadStaffDisplayName() { return headStaffDisplayName; }
    public void setHeadStaffDisplayName(String headStaffDisplayName) { this.headStaffDisplayName = headStaffDisplayName; }
    public UUID getImageFileId() { return imageFileId; }
    public void setImageFileId(UUID imageFileId) { this.imageFileId = imageFileId; }
    public boolean isDeleted() { return deleted; }
    public void setDeleted(boolean deleted) { this.deleted = deleted; }
}
