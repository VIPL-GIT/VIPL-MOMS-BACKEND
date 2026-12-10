package com.tattvamedha.moms.telemedicine.entity;

import com.tattvamedha.moms.telemedicine.entity.enums.ParticipantRole;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** One entry of a session's activity log (opened, consent, joined, ended...). Append-only. */
@Getter
@Setter
@Entity
@Table(name = "tele_session_events")
public class TeleSessionEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id = UUID.randomUUID();

    @Column(name = "session_id", nullable = false, updatable = false)
    private UUID sessionId;

    @Column(name = "event_type", nullable = false, updatable = false, length = 40)
    private String eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_role", nullable = false, updatable = false)
    private ParticipantRole actorRole;

    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    @Column(name = "actor_name", updatable = false, length = 200)
    private String actorName;

    @Column(name = "note", updatable = false, length = 500)
    private String note;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt = Instant.now();
}
