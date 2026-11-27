package com.tattvamedha.moms.consumer.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.consumer.entity.enums.RegistrationStatus;
import com.tattvamedha.moms.consumer.entity.enums.RegistrationType;

/** A patient's registration at a specific hospital, with the hospital's medical record number (MRN). Hospital staff can only access patients registered at their hospital. */
@Getter
@Setter
@Entity
@Table(name = "patient_registrations")
public class PatientRegistration extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    // Updatable only for the supervised merge, which moves a duplicate's registration (and MRN) to the survivor.
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @Column(name = "mrn", nullable = false, updatable = false, length = 30)
    private String mrn;

    @Enumerated(EnumType.STRING)
    @Column(name = "registration_type", nullable = false)
    private RegistrationType registrationType;

    @Column(name = "registered_at", nullable = false)
    private Instant registeredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private RegistrationStatus status = RegistrationStatus.ACTIVE;
}
