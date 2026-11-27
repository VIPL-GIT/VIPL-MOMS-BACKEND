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
import com.tattvamedha.moms.admission.entity.enums.HousekeepingStatus;

/** Assignment of a physical bed (hospital-service) to an operational ward, with housekeeping readiness. */
@Getter
@Setter
@Entity
@Table(name = "ward_beds")
public class WardBed extends HospitalScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ward_id", nullable = false)
    private Ward ward;

    @Column(name = "bed_id", nullable = false, updatable = false)
    private UUID bedId;

    @Column(name = "bed_number", nullable = false, length = 50)
    private String bedNumber;

    @Column(name = "room_number", length = 50)
    private String roomNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "housekeeping_status", nullable = false)
    private HousekeepingStatus housekeepingStatus = HousekeepingStatus.READY;

    /** Copy of the facility register (hospital-service), refreshed by {@code BedManagementService.syncLocations}. */
    @Column(name = "room_id")
    private UUID roomId;

    @Column(name = "room_name", length = 150)
    private String roomName;

    @Column(name = "bed_type", length = 80)
    private String bedType;

    @Column(name = "location_path", length = 600)
    private String locationPath;

    @Column(name = "location_synced_at")
    private java.time.Instant locationSyncedAt;

    @Column(name = "active", nullable = false)
    private boolean active = true;
}
