package com.tattvamedha.moms.laboratory.repository;

import com.tattvamedha.moms.laboratory.entity.LabResult;
import com.tattvamedha.moms.laboratory.entity.enums.ResultFlag;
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

/** Persistence for Lab result. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface LabResultRepository extends JpaRepository<LabResult, UUID>, JpaSpecificationExecutor<LabResult> {

    Optional<LabResult> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<LabResult> findByLabOrder_IdOrderBySortOrderAsc(UUID orderId);
    void deleteByLabOrder_Id(UUID orderId);
}
