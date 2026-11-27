package com.tattvamedha.moms.auth.entity;


import com.tattvamedha.moms.auth.entity.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Persistent RolePermission record owned by the Auth Service. */
@Entity
@Table(name = "auth_role_permissions", uniqueConstraints=@UniqueConstraint(name="uk_role_permission", columnNames={"role_id","permission_id"}))
public class RolePermission extends BaseEntity {

    @Column(name="role_id", nullable=false)
    private UUID roleId;

    @Column(name="permission_id", nullable=false)
    private UUID permissionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=10)
    private PermissionEffect effect = PermissionEffect.ALLOW;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=20)
    private AssignmentStatus status = AssignmentStatus.ACTIVE;

    public RolePermission() { }

    public UUID getRoleId() { return roleId; }
    public void setRoleId(UUID roleId) { this.roleId = roleId; }
    public UUID getPermissionId() { return permissionId; }
    public void setPermissionId(UUID permissionId) { this.permissionId = permissionId; }
    public PermissionEffect getEffect() { return effect; }
    public void setEffect(PermissionEffect effect) { this.effect = effect; }
    public AssignmentStatus getStatus() { return status; }
    public void setStatus(AssignmentStatus status) { this.status = status; }


}
