package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.WardBed;
import com.tattvamedha.moms.admission.entity.enums.HousekeepingStatus;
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

/** Persistence for Ward bed. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface WardBedRepository extends JpaRepository<WardBed, UUID>, JpaSpecificationExecutor<WardBed> {

    Optional<WardBed> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<WardBed> findByWard_IdAndActiveTrueOrderByBedNumberAsc(UUID wardId);
    /** Ward mappings (active or not) of a hospital-service physical bed; any mapping means the bed has history here. */
    long countByTenantIdAndHospitalIdAndBedId(UUID tenantId, UUID hospitalId, UUID bedId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from WardBed b where b.id = :id and b.tenantId = :t and b.hospitalId = :h")
    Optional<WardBed> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);
}
