package com.tattvamedha.moms.records.summary;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** History of a summary version: generated, refreshed, edited, finalized, amendment started, superseded, downloaded. */
@Getter
@Setter
@Entity
@Table(name = "clinical_summary_events")
public class ClinicalSummaryEvent {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "summary_id", nullable = false, updatable = false)
    private UUID summaryId;

    @Column(name = "event", nullable = false, updatable = false, length = 30)
    private String event;

    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Column(name = "actor_name", updatable = false, length = 200)
    private String actorName;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "note", updatable = false, length = 1000)
    private String note;
}
