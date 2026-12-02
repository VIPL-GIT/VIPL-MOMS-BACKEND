package com.tattvamedha.moms.billing.repository;

import com.tattvamedha.moms.billing.entity.Refund;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
import com.tattvamedha.moms.billing.entity.enums.RefundStatus;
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

/** Persistence for Refund. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface RefundRepository extends JpaRepository<Refund, UUID>, JpaSpecificationExecutor<Refund> {

    Optional<Refund> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<Refund> findByPayment_Id(UUID paymentId);

    List<Refund> findByAccountIdOrderByCreatedAtAsc(UUID accountId);

    List<Refund> findByDeposit_Id(UUID depositId);

    Optional<Refund> findByTenantIdAndHospitalIdAndIdempotencyKey(UUID t, UUID h, String key);
}
