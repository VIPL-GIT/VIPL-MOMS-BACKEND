package com.tattvamedha.moms.admission.entity;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** The outgoing nurse's note about one patient in a ward handover. */
@Getter
@Setter
@Entity
@Table(name = "nursing_handover_notes")
public class NursingHandoverNote {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "handover_id", nullable = false, updatable = false)
    private NursingHandover handover;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admission_id", nullable = false, updatable = false)
    private Admission admission;

    @Column(name = "note", nullable = false, length = 2000)
    private String note;
}
