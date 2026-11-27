package com.tattvamedha.moms.records.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.records.entity.enums.AlertType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.entity.enums.Severity;

/** Clinical alert record. */
@Getter
@Setter
@Entity
@Table(name = "clinical_alerts")
public class ClinicalAlert extends TenantScopedEntity {

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "alert_type", nullable = false)
    private AlertType alertType;

    @Column(name = "message", nullable = false, length = 500)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false)
    private Severity severity;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RecordStatus status = RecordStatus.ACTIVE;
}
