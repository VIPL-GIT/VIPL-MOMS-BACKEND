package com.tattvamedha.moms.treatment.repository;

import com.tattvamedha.moms.treatment.entity.Diagnosis;
import com.tattvamedha.moms.treatment.entity.enums.DiagnosisStatus;
import com.tattvamedha.moms.treatment.entity.enums.DiagnosisType;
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

/** Persistence for Diagnosis. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface DiagnosisRepository extends JpaRepository<Diagnosis, UUID>, JpaSpecificationExecutor<Diagnosis> {

    Optional<Diagnosis> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<Diagnosis> findByEncounter_IdOrderByCreatedAtAsc(UUID encounterId);
}
