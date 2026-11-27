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
import com.tattvamedha.moms.laboratory.entity.enums.ResultFlag;

/** Lab result record. */
@Getter
@Setter
@Entity
@Table(name = "lab_results")
public class LabResult extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lab_order_id", nullable = false, updatable = false)
    private LabOrder labOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "parameter_id", nullable = false, updatable = false)
    private LabTestParameter parameter;

    @Column(name = "parameter_name", nullable = false, length = 200)
    private String parameterName;

    @Column(name = "unit", length = 40)
    private String unit;

    @Column(name = "numeric_value", precision = 14, scale = 4)
    private BigDecimal numericValue;

    @Column(name = "text_value", length = 1000)
    private String textValue;

    @Column(name = "reference_range", length = 200)
    private String referenceRange;

    @Enumerated(EnumType.STRING)
    @Column(name = "flag", nullable = false)
    private ResultFlag flag;

    @Column(name = "comment", length = 500)
    private String comment;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;
}
