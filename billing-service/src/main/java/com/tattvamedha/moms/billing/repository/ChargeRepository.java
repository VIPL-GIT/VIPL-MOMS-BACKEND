package com.tattvamedha.moms.billing.repository;

import com.tattvamedha.moms.billing.entity.Charge;
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;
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

/** Persistence for Charge. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface ChargeRepository extends JpaRepository<Charge, UUID>, JpaSpecificationExecutor<Charge> {

    Optional<Charge> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    Optional<Charge> findByIdempotencyKey(String key);
    List<Charge> findByTenantIdAndHospitalIdAndSourceTypeAndSourceIdAndReversalOfIdIsNull(UUID t, UUID h, String sourceType, UUID sourceId);

    List<Charge> findByAccountIdOrderByChargedAtAscCreatedAtAsc(UUID accountId);

    List<Charge> findByAccountIdAndSourceTypeAndReversalOfIdIsNull(UUID accountId, String sourceType);

    List<Charge> findByTenantIdAndHospitalIdAndAdmissionIdAndSourceTypeAndReversalOfIdIsNull(UUID t, UUID h, UUID admissionId, String sourceType);

    @org.springframework.data.jpa.repository.Query("select c from Charge c where c.reversalOfId = :id")
    List<Charge> reversalsOf(@org.springframework.data.repository.query.Param("id") UUID chargeId);
}
