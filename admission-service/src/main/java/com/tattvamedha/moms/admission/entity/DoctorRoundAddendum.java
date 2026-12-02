package com.tattvamedha.moms.admission.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** A later note on a ward round (correction or addition). The round itself is never edited. */
@Getter
@Setter
@Entity
@Table(name = "doctor_round_addenda")
public class DoctorRoundAddendum {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private UUID hospitalId;

    @Column(name = "round_id", nullable = false, updatable = false)
    private UUID roundId;

    @Column(name = "note", nullable = false, updatable = false, length = 2000)
    private String note;

    @Column(name = "added_by", updatable = false)
    private UUID addedBy;

    @Column(name = "added_by_name", updatable = false, length = 200)
    private String addedByName;

    @Column(name = "added_at", nullable = false, updatable = false)
    private Instant addedAt;
}
