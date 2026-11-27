package com.tattvamedha.moms.auth.entity;


import com.tattvamedha.moms.auth.entity.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Persistent Role record owned by the Auth Service. */
@Entity
@Table(name = "auth_roles")
public class Role extends BaseEntity {

    @Column(nullable=false, unique=true, length=100)
    private String code;

    @Column(nullable=false, length=150)
    private String name;

    @Column(length=1000)
    private String description;

    @Column(name="system_defined", nullable=false)
    private boolean systemDefined = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=20)
    private RoleStatus status = RoleStatus.ACTIVE;

    /** Organisation that owns a tenant-specific role (null for global role templates). */
    @Column(name="owner_tenant_id")
    private UUID ownerTenantId;
    /** Hospital that owns a hospital-specific role. */
    @Column(name="owner_hospital_id")
    private UUID ownerHospitalId;
    /** PLATFORM, TENANT, HOSPITAL or SELF: where the role may be assigned. */
    @Column(name="assignable_scope", nullable=false, length=20)
    private String assignableScope = "HOSPITAL";
    /** Locked roles (platform admin, organisation super admin, patient app) ignore tenant and hospital overrides. */
    @Column(name="policy_locked", nullable=false)
    private boolean policyLocked;
    /** Administration level (see RoleLevels): roles can only be created, changed and assigned by a higher level. */
    @Column(name = "admin_level", nullable = false)
    private int adminLevel = RoleLevelsHolder.OPERATIONAL;
    public Role() { }
    public int getAdminLevel() { return adminLevel; }
    public void setAdminLevel(int adminLevel) { this.adminLevel = adminLevel; }
    public UUID getOwnerTenantId() { return ownerTenantId; }
    public void setOwnerTenantId(UUID ownerTenantId) { this.ownerTenantId = ownerTenantId; }
    public UUID getOwnerHospitalId() { return ownerHospitalId; }
    public void setOwnerHospitalId(UUID ownerHospitalId) { this.ownerHospitalId = ownerHospitalId; }
    public String getAssignableScope() { return assignableScope; }
    public void setAssignableScope(String assignableScope) { this.assignableScope = assignableScope; }
    public boolean isPolicyLocked() { return policyLocked; }
    public void setPolicyLocked(boolean policyLocked) { this.policyLocked = policyLocked; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public boolean isSystemDefined() { return systemDefined; }
    public void setSystemDefined(boolean systemDefined) { this.systemDefined = systemDefined; }
    public RoleStatus getStatus() { return status; }
    public void setStatus(RoleStatus status) { this.status = status; }



    /** Default level kept here so the entity does not depend on services. */
    static final class RoleLevelsHolder {
        static final int OPERATIONAL = 10;
        private RoleLevelsHolder() { }
    }
}
