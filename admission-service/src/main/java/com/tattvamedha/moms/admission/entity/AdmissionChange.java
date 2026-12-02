package com.tattvamedha.moms.admission.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** One corrected field of an admission: old and new value, the reason and who changed it. Never updated. */
@Getter
@Setter
@Entity
@Table(name = "admission_changes")
public class AdmissionChange {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private UUID hospitalId;

    @Column(name = "admission_id", nullable = false, updatable = false)
    private UUID admissionId;

    /** The fields changed together in one edit share a group. */
    @Column(name = "change_group", nullable = false, updatable = false)
    private UUID changeGroup;

    @Column(name = "field", nullable = false, updatable = false, length = 40)
    private String field;

    @Column(name = "old_value", updatable = false, length = 600)
    private String oldValue;

    @Column(name = "new_value", updatable = false, length = 600)
    private String newValue;

    @Column(name = "reason", nullable = false, updatable = false, length = 500)
    private String reason;

    @Column(name = "changed_by", updatable = false)
    private UUID changedBy;

    @Column(name = "changed_by_name", updatable = false, length = 200)
    private String changedByName;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;
}
