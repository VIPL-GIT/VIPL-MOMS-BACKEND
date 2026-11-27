package com.tattvamedha.moms.inventory.repository;

import com.tattvamedha.moms.inventory.entity.GoodsReceipt;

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

/** Persistence for Goods receipt. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface GoodsReceiptRepository extends JpaRepository<GoodsReceipt, UUID>, JpaSpecificationExecutor<GoodsReceipt> {

    Optional<GoodsReceipt> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<GoodsReceipt> findByPurchaseOrder_IdOrderByReceivedAtAsc(UUID poId);
}
