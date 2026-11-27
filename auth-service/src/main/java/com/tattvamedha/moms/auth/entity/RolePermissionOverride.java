package com.tattvamedha.moms.auth.entity;

import jakarta.persistence.*;
import java.util.UUID;

/**
 * An explicit ALLOW or DENY of one permission for one role in an organisation (hospitalId null) or one hospital.
 * INHERIT is the absence of a row. A null roleId applies to every role and may only DENY.
 */
@Entity
@Table(name = "auth_role_permission_overrides")
public class RolePermissionOverride extends BaseEntity {
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "hospital_id")
    private UUID hospitalId;
    @Column(name = "role_id")
    private UUID roleId;
    @Column(name = "permission_id", nullable = false)
    private UUID permissionId;
    @Column(nullable = false, length = 10)
    private String decision;
    @Column(length = 500)
    private String reason;

    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public UUID getHospitalId() { return hospitalId; }
    public void setHospitalId(UUID hospitalId) { this.hospitalId = hospitalId; }
    public UUID getRoleId() { return roleId; }
    public void setRoleId(UUID roleId) { this.roleId = roleId; }
    public UUID getPermissionId() { return permissionId; }
    public void setPermissionId(UUID permissionId) { this.permissionId = permissionId; }
    public String getDecision() { return decision; }
    public void setDecision(String decision) { this.decision = decision; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
