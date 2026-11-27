package com.tattvamedha.moms.auth.entity;


import com.tattvamedha.moms.auth.entity.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Persistent Permission record owned by the Auth Service. */
@Entity
@Table(name = "auth_permissions")
public class Permission extends BaseEntity {

    @Column(nullable=false, unique=true, length=160)
    private String code;

    @Column(name="module_code", nullable=false, length=80)
    private String moduleCode;

    @Column(name="resource_code", nullable=false, length=80)
    private String resourceCode;

    @Column(name="action_code", nullable=false, length=80)
    private String actionCode;

    @Column(length=1000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=20)
    private PermissionStatus status = PermissionStatus.ACTIVE;

    @Column(name="display_name", nullable=false, length=200)
    private String displayName;
    @Column(name="submodule_code", length=80)
    private String submoduleCode;
    @Column(name="submodule_name", length=150)
    private String submoduleName;
    /** PLATFORM, TENANT, HOSPITAL or SELF: the level at which the permission is meaningful. */
    @Column(name="scope_type", nullable=false, length=20)
    private String scopeType = "HOSPITAL";
    /** Protected permissions are granted only through platform defaults; overrides never change them. */
    @Column(name="protected_permission", nullable=false)
    private boolean protectedPermission;
    @Column(nullable=false, length=20)
    private String category = "EXECUTE";
    @Column(name="display_order", nullable=false)
    private int displayOrder = 100000;
    public Permission() { }
    @PrePersist
    void defaultDisplayName() {
        if (displayName == null || displayName.isBlank()) displayName = description == null || description.isBlank() ? code : description;
        if (submoduleCode == null && resourceCode != null) submoduleCode = resourceCode.toUpperCase(java.util.Locale.ROOT);
    }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getSubmoduleCode() { return submoduleCode; }
    public void setSubmoduleCode(String submoduleCode) { this.submoduleCode = submoduleCode; }
    public String getSubmoduleName() { return submoduleName; }
    public void setSubmoduleName(String submoduleName) { this.submoduleName = submoduleName; }
    public String getScopeType() { return scopeType; }
    public void setScopeType(String scopeType) { this.scopeType = scopeType; }
    public boolean isProtectedPermission() { return protectedPermission; }
    public void setProtectedPermission(boolean protectedPermission) { this.protectedPermission = protectedPermission; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public int getDisplayOrder() { return displayOrder; }
    public void setDisplayOrder(int displayOrder) { this.displayOrder = displayOrder; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getModuleCode() { return moduleCode; }
    public void setModuleCode(String moduleCode) { this.moduleCode = moduleCode; }
    public String getResourceCode() { return resourceCode; }
    public void setResourceCode(String resourceCode) { this.resourceCode = resourceCode; }
    public String getActionCode() { return actionCode; }
    public void setActionCode(String actionCode) { this.actionCode = actionCode; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public PermissionStatus getStatus() { return status; }
    public void setStatus(PermissionStatus status) { this.status = status; }


}
