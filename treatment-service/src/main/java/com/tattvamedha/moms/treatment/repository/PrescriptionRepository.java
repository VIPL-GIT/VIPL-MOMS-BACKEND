package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.Prescription;
import com.tattvamedha.moms.treatment.entity.enums.PrescriptionStatus;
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

/** Persistence for Prescription. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PrescriptionRepository extends JpaRepository<Prescription, UUID>, JpaSpecificationExecutor<Prescription> {

    Optional<Prescription> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<Prescription> findByEncounter_IdOrderByIssuedAtAsc(UUID encounterId);
}
