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


/** Who occupied which bed when. An open row (released_at IS NULL) is the live allocation. */
@Getter
@Setter
@Entity
@Table(name = "bed_occupancies")
public class BedOccupancy extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admission_id", nullable = false, updatable = false)
    private Admission admission;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ward_bed_id", nullable = false, updatable = false)
    private WardBed wardBed;

    @Column(name = "occupied_at", nullable = false, updatable = false)
    private Instant occupiedAt;

    @Column(name = "released_at")
    private Instant releasedAt;

    @Column(name = "transfer_reason", length = 500)
    private String transferReason;

    /** The bed the patient came from (transfers); null for the first bed of an admission. */
    @jakarta.persistence.ManyToOne(fetch = jakarta.persistence.FetchType.LAZY)
    @jakarta.persistence.JoinColumn(name = "from_ward_bed_id")
    private WardBed fromWardBed;

    @jakarta.persistence.Column(name = "moved_by")
    private java.util.UUID movedBy;

    @jakarta.persistence.Column(name = "moved_by_name", length = 200)
    private String movedByName;
}
