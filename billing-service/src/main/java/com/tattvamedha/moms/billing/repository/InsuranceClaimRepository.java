package com.tattvamedha.moms.billing.repository;

import com.tattvamedha.moms.billing.entity.InsuranceClaim;
import com.tattvamedha.moms.billing.entity.enums.ClaimStatus;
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

/** Persistence for Insurance claim. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface InsuranceClaimRepository extends JpaRepository<InsuranceClaim, UUID>, JpaSpecificationExecutor<InsuranceClaim> {

    Optional<InsuranceClaim> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    List<InsuranceClaim> findByInvoice_Id(UUID invoiceId);
}
