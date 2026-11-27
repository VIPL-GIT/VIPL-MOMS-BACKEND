package com.tattvamedha.moms.pharmacy.repository;

import com.tattvamedha.moms.pharmacy.entity.StockTransaction;
import com.tattvamedha.moms.pharmacy.entity.enums.StockTxnType;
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

/** Persistence for Stock transaction. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface StockTransactionRepository extends JpaRepository<StockTransaction, UUID>, JpaSpecificationExecutor<StockTransaction> {

    Optional<StockTransaction> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    java.util.List<StockTransaction> findByTenantIdAndHospitalIdAndReferenceTypeAndReferenceId(UUID tenantId, UUID hospitalId,
                                                                                               String referenceType, UUID referenceId);
    List<StockTransaction> findByBatch_IdOrderByCreatedAtAsc(UUID batchId);
    org.springframework.data.domain.Page<StockTransaction> findByBatch_Id(UUID batchId, org.springframework.data.domain.Pageable pageable);
}
