package com.tattvamedha.moms.admission.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.admission.entity.enums.ObservationType;

/** Nursing observation record. */
@Getter
@Setter
@Entity
@Table(name = "nursing_observations")
public class NursingObservation extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admission_id", nullable = false, updatable = false)
    private Admission admission;

    @Enumerated(EnumType.STRING)
    @Column(name = "observation_type", nullable = false)
    private ObservationType observationType;

    @Column(name = "observed_at", nullable = false)
    private Instant observedAt;

    @Column(name = "summary", nullable = false, length = 500)
    private String summary;

    @Column(name = "details", length = 4000)
    private String details;

    @Column(name = "recorded_by", nullable = false)
    private UUID recordedBy;

    /** Name of the person who recorded it; kept so authorship survives shift changes. */
    @Column(name = "recorded_by_name", length = 200)
    private String recordedByName;
}
