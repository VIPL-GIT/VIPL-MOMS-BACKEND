package com.tattvamedha.moms.admission.entity;

import com.tattvamedha.moms.admission.entity.enums.HandoverStatus;
import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** A ward handover written by the outgoing shift and acknowledged by an incoming nurse of the same ward. */
@Getter
@Setter
@Entity
@Table(name = "nursing_handovers")
public class NursingHandover extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ward_id", nullable = false, updatable = false)
    private Ward ward;

    @Column(name = "shift_name", length = 80)
    private String shiftName;

    @Column(name = "handed_over_by", nullable = false, updatable = false)
    private UUID handedOverBy;

    @Column(name = "handed_over_by_name", length = 200, updatable = false)
    private String handedOverByName;

    @Column(name = "handed_over_at", nullable = false, updatable = false)
    private Instant handedOverAt;

    @Column(name = "summary", length = 4000)
    private String summary;

    @Column(name = "patients_count", nullable = false)
    private int patientsCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private HandoverStatus status = HandoverStatus.SUBMITTED;

    @Column(name = "acknowledged_by")
    private UUID acknowledgedBy;

    @Column(name = "acknowledged_by_name", length = 200)
    private String acknowledgedByName;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Column(name = "acknowledgement_note", length = 1000)
    private String acknowledgementNote;

    @OneToMany(mappedBy = "handover", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<NursingHandoverNote> notes = new ArrayList<>();
}
