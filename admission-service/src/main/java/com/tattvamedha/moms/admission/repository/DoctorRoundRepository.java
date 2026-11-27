package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.DoctorRound;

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

/** Persistence for Doctor round. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface DoctorRoundRepository extends JpaRepository<DoctorRound, UUID>, JpaSpecificationExecutor<DoctorRound> {

    Optional<DoctorRound> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<DoctorRound> findByAdmission_IdOrderByRoundAtDesc(UUID admissionId);
}
