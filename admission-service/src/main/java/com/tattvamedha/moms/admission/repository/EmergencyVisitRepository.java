package com.tattvamedha.moms.admission.repository;

import com.tattvamedha.moms.admission.entity.EmergencyVisit;
import com.tattvamedha.moms.admission.entity.enums.ArrivalMode;
import com.tattvamedha.moms.admission.entity.enums.EmergencyStatus;
import com.tattvamedha.moms.admission.entity.enums.TriageLevel;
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

/** Persistence for Emergency visit. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface EmergencyVisitRepository extends JpaRepository<EmergencyVisit, UUID>, JpaSpecificationExecutor<EmergencyVisit> {

    Optional<EmergencyVisit> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
}
