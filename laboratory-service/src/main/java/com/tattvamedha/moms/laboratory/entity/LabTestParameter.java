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
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.entity.enums.ResultType;

/** Analyte of a test with reference and critical ranges as configured by the laboratory (not invented). */
@Getter
@Setter
@Entity
@Table(name = "lab_test_parameters")
public class LabTestParameter extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "test_definition_id", nullable = false, updatable = false)
    private LabTestDefinition testDefinition;

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "unit", length = 40)
    private String unit;

    @Enumerated(EnumType.STRING)
    @Column(name = "result_type", nullable = false)
    private ResultType resultType;

    @Column(name = "reference_low", precision = 12, scale = 4)
    private BigDecimal referenceLow;

    @Column(name = "reference_high", precision = 12, scale = 4)
    private BigDecimal referenceHigh;

    @Column(name = "critical_low", precision = 12, scale = 4)
    private BigDecimal criticalLow;

    @Column(name = "critical_high", precision = 12, scale = 4)
    private BigDecimal criticalHigh;

    @Column(name = "reference_text", length = 200)
    private String referenceText;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MasterStatus status = MasterStatus.ACTIVE;
}
