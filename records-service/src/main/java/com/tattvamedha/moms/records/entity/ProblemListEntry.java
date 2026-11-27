package com.tattvamedha.moms.records.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;

/** Chronic / significant conditions (e.g. diabetes, hypertension) carried across encounters. */
@Getter
@Setter
@Entity
@Table(name = "problem_list_entries")
public class ProblemListEntry extends TenantScopedEntity {

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "icd10_code", length = 10)
    private String icd10Code;

    @Column(name = "description", nullable = false, length = 500)
    private String description;

    @Column(name = "onset_date")
    private LocalDate onsetDate;

    @Column(name = "resolved_date")
    private LocalDate resolvedDate;

    @Column(name = "notes", length = 1000)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RecordStatus status = RecordStatus.ACTIVE;
}
