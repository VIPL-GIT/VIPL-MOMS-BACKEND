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
import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import com.tattvamedha.moms.admission.entity.enums.WardType;

/** Ward record. */
@Getter
@Setter
@Entity
@Table(name = "wards")
public class Ward extends HospitalScopedEntity {

    @Column(name = "code", nullable = false, updatable = false, length = 30)
    private String code;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "ward_type", nullable = false)
    private WardType wardType;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "tariff_class", nullable = false, length = 30)
    private String tariffClass;

    @Column(name = "bed_charge_service_id")
    private UUID bedChargeServiceId;

    @Column(name = "nursing_station", length = 100)
    private String nursingStation;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private WardStatus status = WardStatus.ACTIVE;
}
