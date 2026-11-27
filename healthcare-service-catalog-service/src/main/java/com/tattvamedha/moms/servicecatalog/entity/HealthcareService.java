package com.tattvamedha.moms.servicecatalog.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.ServiceType;

/** Healthcare service record. */
@Getter
@Setter
@Entity
@Table(name = "healthcare_services")
public class HealthcareService extends HospitalScopedEntity {

    @Column(name = "code", nullable = false, updatable = false, length = 40)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private ServiceCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "service_type", nullable = false)
    private ServiceType serviceType;

    @Column(name = "department_id")
    private UUID departmentId;

    @Column(name = "description", length = 1000)
    private String description;

    @Column(name = "base_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal basePrice;

    @Column(name = "tax_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxPercent = new BigDecimal("0");

    @Column(name = "hsn_sac_code", length = 12)
    private String hsnSacCode;

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    @Column(name = "requires_appointment", nullable = false)
    private boolean requiresAppointment = false;

    @Column(name = "requires_consent", nullable = false)
    private boolean requiresConsent = false;

    @Column(name = "discount_allowed", nullable = false)
    private boolean discountAllowed = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private CatalogStatus status = CatalogStatus.ACTIVE;
}
