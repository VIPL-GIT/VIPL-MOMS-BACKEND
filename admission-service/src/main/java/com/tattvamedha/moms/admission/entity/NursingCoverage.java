package com.tattvamedha.moms.admission.entity;

import com.tattvamedha.moms.admission.entity.enums.CoverageRole;
import com.tattvamedha.moms.admission.entity.enums.CoverageType;
import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * One period during which a nurse covers wards (or, for senior nurses and supervisors, the whole hospital).
 * Patients are never assigned to the nurse: whoever covers the patient's current ward at the moment of an action may
 * act, subject to their permissions. Shift times come from the roster entry, never from fixed shift templates.
 */
@Getter
@Setter
@Entity
@Table(name = "nursing_coverage")
public class NursingCoverage extends HospitalScopedEntity {

    @Column(name = "staff_id", nullable = false, updatable = false)
    private UUID staffId;

    @Column(name = "staff_name", nullable = false, length = 200)
    private String staffName;

    @Enumerated(EnumType.STRING)
    @Column(name = "coverage_role", nullable = false, length = 30)
    private CoverageRole coverageRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "coverage_type", nullable = false, length = 30)
    private CoverageType coverageType;

    @Column(name = "hospital_wide", nullable = false)
    private boolean hospitalWide;

    @Column(name = "shift_name", nullable = false, length = 80)
    private String shiftName;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(name = "substitutes_for_staff_id")
    private UUID substitutesForStaffId;

    @Column(name = "substitutes_for_name", length = 200)
    private String substitutesForName;

    @Column(name = "supervisor_staff_id")
    private UUID supervisorStaffId;

    @Column(name = "supervisor_name", length = 200)
    private String supervisorName;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "nursing_coverage_wards", joinColumns = @JoinColumn(name = "coverage_id"))
    @Column(name = "ward_id", nullable = false)
    private Set<UUID> wardIds = new LinkedHashSet<>();

    public boolean activeAt(Instant at) {
        return cancelledAt == null && !at.isBefore(startsAt) && at.isBefore(endsAt);
    }
}
