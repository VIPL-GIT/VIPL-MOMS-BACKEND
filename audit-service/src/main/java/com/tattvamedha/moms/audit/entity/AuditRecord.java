package com.tattvamedha.moms.audit.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.audit.entity.enums.AuditCategory;

/** Immutable audit event. The table rejects UPDATE and DELETE at the database level. */
@Getter
@Setter
@Entity
@Table(name = "audit_records")
public class AuditRecord extends HospitalScopedEntity {

    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Column(name = "source_service", nullable = false, updatable = false, length = 60)
    private String sourceService;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, updatable = false)
    private AuditCategory category;

    @Column(name = "action", nullable = false, updatable = false, length = 100)
    private String action;

    @Column(name = "entity_type", nullable = false, updatable = false, length = 100)
    private String entityType;

    @Column(name = "entity_id", updatable = false)
    private UUID entityId;

    @Column(name = "patient_id", updatable = false)
    private UUID patientId;

    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Column(name = "actor_name", updatable = false, length = 150)
    private String actorName;

    @Column(name = "description", updatable = false, length = 1000)
    private String description;

    @Column(name = "trace_id", updatable = false, length = 100)
    private String traceId;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;
}
