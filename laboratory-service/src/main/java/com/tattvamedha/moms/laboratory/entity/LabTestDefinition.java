package com.tattvamedha.moms.laboratory.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.entity.enums.SpecimenType;

/** Laboratory test master, linked to the billable catalog service that clinicians order. */
@Getter
@Setter
@Entity
@Table(name = "lab_test_definitions")
public class LabTestDefinition extends HospitalScopedEntity {

    @Column(name = "code", nullable = false, updatable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "service_id", nullable = false)
    private UUID serviceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "section", nullable = false)
    private LabSection section;

    @Enumerated(EnumType.STRING)
    @Column(name = "specimen_type", nullable = false)
    private SpecimenType specimenType;

    @Column(name = "container", length = 80)
    private String container;

    @Column(name = "turnaround_hours")
    private Integer turnaroundHours;

    @Column(name = "method", length = 200)
    private String method;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MasterStatus status = MasterStatus.ACTIVE;
}
