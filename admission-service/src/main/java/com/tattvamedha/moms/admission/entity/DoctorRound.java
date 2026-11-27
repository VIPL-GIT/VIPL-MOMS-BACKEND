package com.tattvamedha.moms.admission.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;


/** Doctor round record. */
@Getter
@Setter
@Entity
@Table(name = "doctor_rounds")
public class DoctorRound extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "admission_id", nullable = false, updatable = false)
    private Admission admission;

    @Column(name = "doctor_id", nullable = false)
    private UUID doctorId;

    @Column(name = "doctor_name", nullable = false, length = 200)
    private String doctorName;

    @Column(name = "round_at", nullable = false)
    private Instant roundAt;

    @Column(name = "findings", nullable = false, length = 4000)
    private String findings;

    @Column(name = "plan", length = 4000)
    private String plan;
}
