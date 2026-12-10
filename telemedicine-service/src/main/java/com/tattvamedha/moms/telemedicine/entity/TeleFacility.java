package com.tattvamedha.moms.telemedicine.entity;

import com.tattvamedha.moms.common.persistence.TenantScopedEntity;
import com.tattvamedha.moms.telemedicine.entity.enums.FacilityLevel;
import jakarta.persistence.*;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** A MOMS hospital placed in the organisation's telemedicine network (its level and the hub it escalates to). */
@Getter
@Setter
@Entity
@Table(name = "tele_facilities")
public class TeleFacility extends TenantScopedEntity {

    @Column(name = "hospital_id", nullable = false, updatable = false)
    private UUID hospitalId;

    @Column(name = "hospital_name", nullable = false, length = 250)
    private String hospitalName;

    @Enumerated(EnumType.STRING)
    @Column(name = "facility_level", nullable = false)
    private FacilityLevel facilityLevel;

    @Column(name = "parent_hospital_id")
    private UUID parentHospitalId;

    @Column(name = "hub", nullable = false)
    private boolean hub;

    @Column(name = "hfr_id", length = 40)
    private String hfrId;

    @Column(name = "district", length = 120)
    private String district;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "pmjay_empanelled", nullable = false)
    private boolean pmjayEmpanelled;

    @Column(name = "aam_designated", nullable = false)
    private boolean aamDesignated;
}
