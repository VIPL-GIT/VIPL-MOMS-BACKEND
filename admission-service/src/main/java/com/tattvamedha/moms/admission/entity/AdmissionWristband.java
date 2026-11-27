package com.tattvamedha.moms.admission.entity;

import com.tattvamedha.moms.admission.entity.enums.WristbandStatus;
import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/**
 * The patient's wristband for one admission. The barcode carries only {@link #token}, a random server-issued value;
 * the UHID is printed for people to read. A replaced or revoked band, or any band of a closed admission, no longer
 * resolves to the patient's active care.
 */
@Getter
@Setter
@Entity
@Table(name = "admission_wristbands")
public class AdmissionWristband extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admission_id", nullable = false, updatable = false)
    private Admission admission;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "token", nullable = false, updatable = false, length = 64)
    private String token;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private WristbandStatus status = WristbandStatus.ACTIVE;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private Instant issuedAt;

    @Column(name = "issued_by", updatable = false)
    private UUID issuedBy;

    @Column(name = "issued_by_name", length = 200, updatable = false)
    private String issuedByName;

    @Column(name = "print_count", nullable = false)
    private int printCount;

    @Column(name = "last_printed_at")
    private Instant lastPrintedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "ended_by")
    private UUID endedBy;

    @Column(name = "end_reason", length = 500)
    private String endReason;
}
