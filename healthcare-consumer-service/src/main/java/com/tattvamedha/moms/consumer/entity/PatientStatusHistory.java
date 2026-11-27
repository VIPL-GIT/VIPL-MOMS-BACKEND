package com.tattvamedha.moms.consumer.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import com.tattvamedha.moms.consumer.entity.enums.PatientStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** One patient lifecycle change (ACTIVE, INACTIVE, DECEASED, MERGED) with its reason. */
@Getter
@Setter
@Entity
@Table(name = "patient_status_history")
public class PatientStatusHistory extends TenantScopedEntity {
    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;
    @Column(name = "hospital_id", updatable = false)
    private UUID hospitalId;
    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", nullable = false, length = 20)
    private PatientStatus fromStatus;
    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 20)
    private PatientStatus toStatus;
    @Column(length = 500)
    private String reason;
    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;
}
