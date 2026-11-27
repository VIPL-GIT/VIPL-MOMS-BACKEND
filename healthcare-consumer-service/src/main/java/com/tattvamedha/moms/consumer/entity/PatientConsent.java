package com.tattvamedha.moms.consumer.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.consumer.entity.enums.ConsentStatus;
import com.tattvamedha.moms.consumer.entity.enums.ConsentType;
import com.tattvamedha.moms.consumer.entity.enums.Relationship;

/** Recorded patient (or guardian) consent, with withdrawal history. Used for DPDP-style purpose limitation. */
@Getter
@Setter
@Entity
@Table(name = "patient_consents")
public class PatientConsent extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false, updatable = false)
    private Patient patient;

    @Column(name = "recorded_hospital_id", nullable = false, updatable = false)
    private UUID recordedHospitalId;

    @Enumerated(EnumType.STRING)
    @Column(name = "consent_type", nullable = false, updatable = false)
    private ConsentType consentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ConsentStatus status = ConsentStatus.GRANTED;

    @Column(name = "granted_by_name", nullable = false, length = 150)
    private String grantedByName;

    @Enumerated(EnumType.STRING)
    @Column(name = "granted_by_relationship")
    private Relationship grantedByRelationship;

    @Column(name = "purpose", nullable = false, length = 500)
    private String purpose;

    @Column(name = "granted_at", nullable = false)
    private Instant grantedAt;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    @Column(name = "withdrawal_reason", length = 500)
    private String withdrawalReason;

    @Column(name = "document_reference", length = 300)
    private String documentReference;
}
