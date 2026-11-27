package com.tattvamedha.moms.inventory.repository;

import com.tattvamedha.moms.inventory.entity.PurchaseOrder;
import com.tattvamedha.moms.inventory.entity.enums.PurchaseOrderStatus;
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

/** Persistence for Purchase order. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, UUID>, JpaSpecificationExecutor<PurchaseOrder> {

    Optional<PurchaseOrder> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PurchaseOrder p where p.id = :id and p.tenantId = :t and p.hospitalId = :h")
    Optional<PurchaseOrder> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);
}
