package com.tattvamedha.moms.admission.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * Phase 25: one doctor's responsibility for an admission (attending, admitting, consultant, covering or emergency
 * access), with when it started, when it expires and when / why it ended. Never deleted; ending fills ended_*.
 */
@Getter
@Setter
@Entity
@Table(name = "admission_care_team")
public class CareTeamMember extends HospitalScopedEntity {

    @Column(name = "admission_id", nullable = false, updatable = false)
    private UUID admissionId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "staff_id", nullable = false, updatable = false)
    private UUID staffId;

    @Column(name = "staff_name", length = 200)
    private String staffName;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "department_name", length = 200)
    private String departmentName;

    @Column(name = "role", nullable = false, updatable = false, length = 20)
    private String role;

    @Column(name = "source_type", nullable = false, updatable = false, length = 30)
    private String sourceType;

    @Column(name = "source_id", updatable = false)
    private UUID sourceId;

    @Column(name = "reason", length = 500)
    private String reason;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "ended_by")
    private UUID endedBy;

    @Column(name = "ended_by_name", length = 200)
    private String endedByName;

    @Column(name = "end_reason", length = 500)
    private String endReason;

    @Column(name = "added_by")
    private UUID addedBy;

    @Column(name = "added_by_name", length = 200)
    private String addedByName;

    /** Active at the given time: started, not ended and not expired. */
    public boolean activeAt(Instant t) {
        return !startedAt.isAfter(t) && endedAt == null && (expiresAt == null || expiresAt.isAfter(t));
    }
}
