package com.tattvamedha.moms.billing.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Phase 24: a GST rule that overrides the catalogue rate for matching charges (e.g. room rent above a threshold). */
@Getter
@Setter
@Entity
@Table(name = "tax_rules")
public class TaxRule extends com.tattvamedha.moms.common.persistence.AuditableEntity {

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "hospital_id")
    private UUID hospitalId;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "charge_category", nullable = false, length = 40)
    private String chargeCategory;

    @Column(name = "min_unit_price_exclusive", precision = 12, scale = 2)
    private BigDecimal minUnitPriceExclusive;

    @Column(name = "rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal ratePercent;

    @Column(name = "hsn_sac_code", length = 12)
    private String hsnSacCode;

    @Column(name = "exclude_tariff_classes", length = 300)
    private String excludeTariffClasses;

    @Column(name = "exclude_ward_types", length = 300)
    private String excludeWardTypes;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "ACTIVE";

    @Column(name = "legal_reference", length = 500)
    private String legalReference;

    @Column(name = "review_note", length = 500)
    private String reviewNote;
}
