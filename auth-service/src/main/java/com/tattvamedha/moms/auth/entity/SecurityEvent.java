package com.tattvamedha.moms.auth.entity;


import com.tattvamedha.moms.auth.entity.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Persistent SecurityEvent record owned by the Auth Service. */
@Entity
@Table(name = "auth_security_events", indexes={@Index(name="idx_event_user_time", columnList="user_account_id,occurred_at"), @Index(name="idx_event_type_time", columnList="event_type,occurred_at")})
public class SecurityEvent extends BaseEntity {

    @Column(name="user_account_id")
    private UUID userAccountId;

    @Enumerated(EnumType.STRING)
    @Column(name="event_type", nullable=false, length=50)
    private SecurityEventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=20)
    private SecurityEventSeverity severity = SecurityEventSeverity.INFO;

    @Column(nullable=false, length=2000)
    private String description;

    @Column(name="ip_address", length=64)
    private String ipAddress;

    @Column(name="device_hash", length=128)
    private String deviceHash;

    @Column(name="correlation_id", length=100)
    private String correlationId;

    @Column(name="occurred_at", nullable=false)
    private Instant occurredAt = Instant.now();

    public SecurityEvent() { }

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }
    public SecurityEventType getEventType() { return eventType; }
    public void setEventType(SecurityEventType eventType) { this.eventType = eventType; }
    public SecurityEventSeverity getSeverity() { return severity; }
    public void setSeverity(SecurityEventSeverity severity) { this.severity = severity; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    public String getDeviceHash() { return deviceHash; }
    public void setDeviceHash(String deviceHash) { this.deviceHash = deviceHash; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }


}
