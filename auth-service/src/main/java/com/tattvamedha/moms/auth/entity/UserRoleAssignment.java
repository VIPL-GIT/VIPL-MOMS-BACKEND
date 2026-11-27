package com.tattvamedha.moms.auth.entity;


import com.tattvamedha.moms.auth.entity.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Persistent UserRoleAssignment record owned by the Auth Service. */
@Entity
@Table(name = "auth_user_role_assignments", indexes=@Index(name="idx_assignment_user_status", columnList="user_account_id,status"))
public class UserRoleAssignment extends BaseEntity {

    @Column(name="user_account_id", nullable=false)
    private UUID userAccountId;

    @Column(name="role_id", nullable=false)
    private UUID roleId;

    @Column(name="organization_id")
    private UUID organizationId;

    @Column(name="hospital_id")
    private UUID hospitalId;

    @Column(name="department_id")
    private UUID departmentId;

    @Column(name="effective_from", nullable=false)
    private Instant effectiveFrom = Instant.now();

    @Column(name="effective_until")
    private Instant effectiveUntil;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=20)
    private AssignmentStatus status = AssignmentStatus.ACTIVE;

    @Column(name="assigned_by")
    private UUID assignedBy;

    @Column(name="revoked_at")
    private Instant revokedAt;

    @Column(name="revoke_reason", length=500)
    private String revokeReason;

    public UserRoleAssignment() { }

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }
    public UUID getRoleId() { return roleId; }
    public void setRoleId(UUID roleId) { this.roleId = roleId; }
    public UUID getOrganizationId() { return organizationId; }
    public void setOrganizationId(UUID organizationId) { this.organizationId = organizationId; }
    public UUID getHospitalId() { return hospitalId; }
    public void setHospitalId(UUID hospitalId) { this.hospitalId = hospitalId; }
    public UUID getDepartmentId() { return departmentId; }
    public void setDepartmentId(UUID departmentId) { this.departmentId = departmentId; }
    public Instant getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(Instant effectiveFrom) { this.effectiveFrom = effectiveFrom; }
    public Instant getEffectiveUntil() { return effectiveUntil; }
    public void setEffectiveUntil(Instant effectiveUntil) { this.effectiveUntil = effectiveUntil; }
    public AssignmentStatus getStatus() { return status; }
    public void setStatus(AssignmentStatus status) { this.status = status; }
    public UUID getAssignedBy() { return assignedBy; }
    public void setAssignedBy(UUID assignedBy) { this.assignedBy = assignedBy; }
    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }
    public String getRevokeReason() { return revokeReason; }
    public void setRevokeReason(String revokeReason) { this.revokeReason = revokeReason; }


    public boolean isEffective(Instant now) {
        return status == AssignmentStatus.ACTIVE
                && (effectiveFrom == null || !effectiveFrom.isAfter(now))
                && (effectiveUntil == null || effectiveUntil.isAfter(now));
    }

}
