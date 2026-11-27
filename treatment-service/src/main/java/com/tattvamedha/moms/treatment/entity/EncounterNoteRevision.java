package com.tattvamedha.moms.treatment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;


/** Immutable amendment history: the previous text of a clinical note field each time it changes. */
@Getter
@Setter
@Entity
@Table(name = "encounter_note_revisions")
public class EncounterNoteRevision extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "encounter_id", nullable = false, updatable = false)
    private Encounter encounter;

    @Column(name = "field_name", nullable = false, updatable = false, length = 60)
    private String fieldName;

    @Column(name = "previous_text", updatable = false, columnDefinition = "TEXT")
    private String previousText;

    @Column(name = "new_text", updatable = false, columnDefinition = "TEXT")
    private String newText;

    @Column(name = "amendment", nullable = false, updatable = false)
    private boolean amendment = false;

    @Column(name = "reason", updatable = false, length = 500)
    private String reason;

    @Column(name = "revised_by", updatable = false)
    private UUID revisedBy;
}
