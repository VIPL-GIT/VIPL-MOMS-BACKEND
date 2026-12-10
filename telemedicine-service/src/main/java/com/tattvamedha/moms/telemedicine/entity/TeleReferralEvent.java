package com.tattvamedha.moms.telemedicine.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** One entry of a referral's history (requested, accepted, escalated, advised...). Append-only. */
@Getter
@Setter
@Entity
@Table(name = "tele_referral_events")
public class TeleReferralEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "referral_id", nullable = false, updatable = false)
    private UUID referralId;

    /** The hospital the actor acted from (spoke or hub); NULL for the system. */
    @Column(name = "hospital_id", updatable = false)
    private UUID hospitalId;

    @Column(name = "event_type", nullable = false, updatable = false, length = 40)
    private String eventType;

    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    @Column(name = "actor_name", updatable = false, length = 200)
    private String actorName;

    @Column(name = "note", updatable = false, length = 500)
    private String note;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt = Instant.now();
}
