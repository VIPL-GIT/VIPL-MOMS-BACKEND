package com.tattvamedha.moms.inventory.entity;

import com.tattvamedha.moms.common.persistence.HospitalScopedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;

/** Supplier record. */
@Getter
@Setter
@Entity
@Table(name = "suppliers")
public class Supplier extends HospitalScopedEntity {

    @Column(name = "code", nullable = false, updatable = false, length = 30)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "gstin", length = 15)
    private String gstin;

    @Column(name = "drug_license_number", length = 60)
    private String drugLicenseNumber;

    @Column(name = "contact_person", length = 150)
    private String contactPerson;

    @Column(name = "mobile", length = 10)
    private String mobile;

    @Column(name = "email", length = 200)
    private String email;

    @Column(name = "address", length = 500)
    private String address;

    @Column(name = "payment_terms_days")
    private Integer paymentTermsDays;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MasterStatus status = MasterStatus.ACTIVE;
}
