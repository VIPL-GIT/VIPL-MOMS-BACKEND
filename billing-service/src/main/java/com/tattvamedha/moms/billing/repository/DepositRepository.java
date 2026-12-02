package com.tattvamedha.moms.billing.repository;

import com.tattvamedha.moms.billing.entity.Deposit;
import com.tattvamedha.moms.billing.entity.enums.DepositStatus;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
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

/** Persistence for Advance deposit. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface DepositRepository extends JpaRepository<Deposit, UUID>, JpaSpecificationExecutor<Deposit> {

    Optional<Deposit> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Deposit d where d.id = :id and d.tenantId = :t and d.hospitalId = :h")
    Optional<Deposit> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);

    List<Deposit> findByAccountIdOrderByReceivedAtAsc(UUID accountId);

    Optional<Deposit> findByTenantIdAndHospitalIdAndIdempotencyKey(UUID t, UUID h, String key);
}
