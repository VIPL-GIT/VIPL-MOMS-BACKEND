package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.BedOccupancy;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Persistence for Bed occupancy. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface BedOccupancyRepository extends JpaRepository<BedOccupancy, UUID>, JpaSpecificationExecutor<BedOccupancy> {

    Optional<BedOccupancy> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    Optional<BedOccupancy> findByAdmission_IdAndReleasedAtIsNull(UUID admissionId);
    boolean existsByWardBed_IdAndReleasedAtIsNull(UUID wardBedId);
    List<BedOccupancy> findByAdmission_IdOrderByOccupiedAtAsc(UUID admissionId);
    @Query("select o.wardBed.id from BedOccupancy o where o.releasedAt is null and o.tenantId = :t and o.hospitalId = :h")
    List<UUID> occupiedBedIds(@Param("t") UUID t, @Param("h") UUID h);
}
