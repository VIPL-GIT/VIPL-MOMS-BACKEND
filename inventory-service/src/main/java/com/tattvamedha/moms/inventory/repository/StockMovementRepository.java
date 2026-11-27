package com.tattvamedha.moms.inventory.repository;

import com.tattvamedha.moms.inventory.entity.StockMovement;
import com.tattvamedha.moms.inventory.entity.enums.MovementType;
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

/** Persistence for Stock movement. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface StockMovementRepository extends JpaRepository<StockMovement, UUID>, JpaSpecificationExecutor<StockMovement> {

    Optional<StockMovement> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    java.util.List<StockMovement> findByTenantIdAndHospitalIdAndReferenceTypeAndReferenceId(UUID tenantId, UUID hospitalId,
                                                                                            String referenceType, UUID referenceId);
}
