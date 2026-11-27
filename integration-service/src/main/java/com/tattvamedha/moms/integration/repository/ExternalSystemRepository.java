package com.tattvamedha.moms.integration.repository;

import com.tattvamedha.moms.integration.entity.ExternalSystem;
import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;
import com.tattvamedha.moms.integration.entity.enums.SystemType;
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

/** Persistence for External system. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ExternalSystemRepository extends JpaRepository<ExternalSystem, UUID>, JpaSpecificationExecutor<ExternalSystem> {

    Optional<ExternalSystem> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    boolean existsByTenantIdAndHospitalIdAndCodeIgnoreCase(UUID tenantId, UUID hospitalId, String code);
    boolean existsByTenantIdAndHospitalIdAndCodeIgnoreCaseAndIdNot(UUID tenantId, UUID hospitalId, String code, UUID id);
}
