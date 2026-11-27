package com.tattvamedha.moms.radiology.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.radiology.entity.enums.MasterStatus;
import com.tattvamedha.moms.radiology.entity.enums.Modality;

/** Imaging examination record. */
@Getter
@Setter
@Entity
@Table(name = "imaging_examinations")
public class ImagingExamination extends HospitalScopedEntity {

    @Column(name = "code", nullable = false, updatable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "service_id", nullable = false)
    private UUID serviceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "modality", nullable = false)
    private Modality modality;

    @Column(name = "body_part", length = 100)
    private String bodyPart;

    @Column(name = "contrast_required", nullable = false)
    private boolean contrastRequired = false;

    @Column(name = "preparation_instructions", length = 1000)
    private String preparationInstructions;

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MasterStatus status = MasterStatus.ACTIVE;
}
