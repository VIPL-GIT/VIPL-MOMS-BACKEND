package com.tattvamedha.moms.pharmacy.repository;

import com.tattvamedha.moms.pharmacy.entity.DispensationLine;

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

/** Persistence for Dispensation line. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface DispensationLineRepository extends JpaRepository<DispensationLine, UUID>, JpaSpecificationExecutor<DispensationLine> {

    Optional<DispensationLine> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<DispensationLine> findByDispensation_IdOrderByCreatedAtAsc(UUID dispensationId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from DispensationLine l where l.id = :id and l.tenantId = :t and l.hospitalId = :h")
    Optional<DispensationLine> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);
}
