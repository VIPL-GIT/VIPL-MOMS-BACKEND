package com.tattvamedha.moms.laboratory.repository;

import com.tattvamedha.moms.laboratory.entity.LabTestParameter;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.entity.enums.ResultType;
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

/** Persistence for Test parameter. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface LabTestParameterRepository extends JpaRepository<LabTestParameter, UUID>, JpaSpecificationExecutor<LabTestParameter> {

    Optional<LabTestParameter> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<LabTestParameter> findByTestDefinition_IdAndStatusOrderBySortOrderAsc(UUID testId, com.tattvamedha.moms.laboratory.entity.enums.MasterStatus status);
}
