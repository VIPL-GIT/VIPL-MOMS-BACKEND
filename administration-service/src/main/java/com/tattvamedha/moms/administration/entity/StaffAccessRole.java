package com.tattvamedha.moms.administration.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "staff_access_roles")
public class StaffAccessRole extends BaseEntity {

    @Column(name = "staff_id", nullable = false)
    private UUID staffId;

    @Column(name = "role_code", nullable = false, length = 100)
    private String roleCode;

    @Column(name = "primary_role", nullable = false)
    private boolean primaryRole;

    public UUID getStaffId() { return staffId; }
    public void setStaffId(UUID staffId) { this.staffId = staffId; }
    public String getRoleCode() { return roleCode; }
    public void setRoleCode(String roleCode) { this.roleCode = roleCode; }
    public boolean isPrimaryRole() { return primaryRole; }
    public void setPrimaryRole(boolean primaryRole) { this.primaryRole = primaryRole; }
}
