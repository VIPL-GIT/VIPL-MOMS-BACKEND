package com.tattvamedha.moms.auth.entity;

import jakarta.persistence.*;
import java.util.UUID;

/**
 * What administrators at a lower scope may decide for one permission. Platform rules have no tenant; an
 * organisation may narrow (never widen) what its hospitals may decide with a rule carrying its tenantId.
 */
@Entity
@Table(name = "auth_permission_delegation_rules")
public class PermissionDelegationRule extends BaseEntity {
    @Column(name = "permission_id", nullable = false)
    private UUID permissionId;
    @Column(name = "tenant_id")
    private UUID tenantId;
    @Column(name = "target_scope", nullable = false, length = 20)
    private String targetScope;
    @Column(name = "allow_grant", nullable = false)
    private boolean allowGrant;
    @Column(name = "allow_deny", nullable = false)
    private boolean allowDeny;
    @Column(nullable = false)
    private boolean active = true;

    public UUID getPermissionId() { return permissionId; }
    public void setPermissionId(UUID permissionId) { this.permissionId = permissionId; }
    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public String getTargetScope() { return targetScope; }
    public void setTargetScope(String targetScope) { this.targetScope = targetScope; }
    public boolean isAllowGrant() { return allowGrant; }
    public void setAllowGrant(boolean allowGrant) { this.allowGrant = allowGrant; }
    public boolean isAllowDeny() { return allowDeny; }
    public void setAllowDeny(boolean allowDeny) { this.allowDeny = allowDeny; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
