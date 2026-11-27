package com.tattvamedha.moms.department.entity;

import com.tattvamedha.moms.department.entity.enums.DepartmentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "department_status_history", indexes = @Index(name = "idx_department_status_history", columnList = "department_id,created_at"))
public class DepartmentStatusHistory extends BaseEntity {
    @Column(name = "department_id", nullable = false)
    private UUID departmentId;
    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 30)
    private DepartmentStatus fromStatus;
    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 30)
    private DepartmentStatus toStatus;
    @Column(nullable = false, length = 500)
    private String reason;
    @Column(name = "changed_by", nullable = false)
    private UUID changedBy;

    public UUID getDepartmentId() { return departmentId; }
    public void setDepartmentId(UUID departmentId) { this.departmentId = departmentId; }
    public DepartmentStatus getFromStatus() { return fromStatus; }
    public void setFromStatus(DepartmentStatus fromStatus) { this.fromStatus = fromStatus; }
    public DepartmentStatus getToStatus() { return toStatus; }
    public void setToStatus(DepartmentStatus toStatus) { this.toStatus = toStatus; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public UUID getChangedBy() { return changedBy; }
    public void setChangedBy(UUID changedBy) { this.changedBy = changedBy; }
}
