package com.tattvamedha.moms.treatment.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import com.tattvamedha.moms.treatment.entity.enums.InfusionEventType;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Start, monitoring check, pause, resume, completion or stop of an infusion, by the nurse who did it. */
@Getter
@Setter
@Entity
@Table(name = "infusion_events")
public class InfusionEvent extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "infusion_id", nullable = false, updatable = false)
    private Infusion infusion;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 20, updatable = false)
    private InfusionEventType eventType;

    @Column(name = "event_at", nullable = false, updatable = false)
    private Instant eventAt;

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private UUID recordedBy;

    @Column(name = "recorded_by_name", length = 200, updatable = false)
    private String recordedByName;

    @Column(name = "rate_observed", length = 120, updatable = false)
    private String rateObserved;

    @Column(name = "volume_infused", length = 120, updatable = false)
    private String volumeInfused;

    @Column(name = "site_condition", length = 200, updatable = false)
    private String siteCondition;

    @Column(name = "note", length = 1000, updatable = false)
    private String note;

    @Column(name = "idempotency_key", length = 80, updatable = false)
    private String idempotencyKey;
}
