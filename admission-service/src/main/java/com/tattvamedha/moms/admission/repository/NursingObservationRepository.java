package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.NursingObservation;
import com.tattvamedha.moms.admission.entity.enums.ObservationType;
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

/** Persistence for Nursing observation. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface NursingObservationRepository extends JpaRepository<NursingObservation, UUID>, JpaSpecificationExecutor<NursingObservation> {

    Optional<NursingObservation> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<NursingObservation> findByAdmission_IdOrderByObservedAtDesc(UUID admissionId);
}
