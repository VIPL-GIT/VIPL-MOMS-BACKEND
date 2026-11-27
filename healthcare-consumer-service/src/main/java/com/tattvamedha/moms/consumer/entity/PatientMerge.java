package com.tattvamedha.moms.consumer.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Record of a supervised merge: the source identity was retired into the survivor. */
@Getter
@Setter
@Entity
@Table(name = "patient_merges")
public class PatientMerge extends TenantScopedEntity {
    @Column(name = "source_patient_id", nullable = false, updatable = false)
    private UUID sourcePatientId;
    @Column(name = "survivor_patient_id", nullable = false, updatable = false)
    private UUID survivorPatientId;
    @Column(name = "hospital_id", updatable = false)
    private UUID hospitalId;
    @Column(nullable = false, length = 500)
    private String reason;
    @Column(name = "moved_registrations", nullable = false)
    private int movedRegistrations;
    @Column(name = "moved_contacts", nullable = false)
    private int movedContacts;
    @Column(name = "filled_fields", length = 500)
    private String filledFields;
    @Column(name = "merged_at", nullable = false)
    private Instant mergedAt;
}
