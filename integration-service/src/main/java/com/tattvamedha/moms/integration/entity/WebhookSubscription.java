package com.tattvamedha.moms.integration.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;

/** Webhook subscription record. */
@Getter
@Setter
@Entity
@Table(name = "webhook_subscriptions")
public class WebhookSubscription extends HospitalScopedEntity {

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "target_url", nullable = false, length = 500)
    private String targetUrl;

    @Column(name = "event_types", nullable = false, length = 1000)
    private String eventTypes;

    @Column(name = "secret_ciphertext", nullable = false, length = 500)
    private String secretCiphertext;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private IntegrationStatus status = IntegrationStatus.ACTIVE;
}
