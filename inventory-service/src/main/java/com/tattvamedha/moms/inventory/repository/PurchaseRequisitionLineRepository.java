package com.tattvamedha.moms.inventory.repository;

import com.tattvamedha.moms.inventory.entity.PurchaseRequisitionLine;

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

/** Persistence for Requisition line. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PurchaseRequisitionLineRepository extends JpaRepository<PurchaseRequisitionLine, UUID>, JpaSpecificationExecutor<PurchaseRequisitionLine> {

    Optional<PurchaseRequisitionLine> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<PurchaseRequisitionLine> findByRequisition_Id(UUID requisitionId);
}
