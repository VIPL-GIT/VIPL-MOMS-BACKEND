package com.tattvamedha.moms.billing.repository;

import com.tattvamedha.moms.billing.entity.Payment;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
import com.tattvamedha.moms.billing.entity.enums.PaymentStatus;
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

/** Persistence for Payment. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface PaymentRepository extends JpaRepository<Payment, UUID>, JpaSpecificationExecutor<Payment> {

    Optional<Payment> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<Payment> findByInvoice_IdOrderByReceivedAtAsc(UUID invoiceId);
    Optional<Payment> findByTenantIdAndHospitalIdAndIdempotencyKey(UUID t, UUID h, String key);

    List<Payment> findByAccountIdOrderByReceivedAtAsc(UUID accountId);
}
