package com.tattvamedha.moms.pharmacy.repository;

import com.tattvamedha.moms.pharmacy.entity.StockPolicy;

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

/** Persistence for Reorder policy. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface StockPolicyRepository extends JpaRepository<StockPolicy, UUID>, JpaSpecificationExecutor<StockPolicy> {

    Optional<StockPolicy> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
}
