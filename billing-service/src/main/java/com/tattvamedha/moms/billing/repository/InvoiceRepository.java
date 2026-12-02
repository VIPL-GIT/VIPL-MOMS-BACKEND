package com.tattvamedha.moms.billing.repository;

import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceType;
import com.tattvamedha.moms.billing.entity.enums.PayerType;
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

/** Persistence for Invoice. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface InvoiceRepository extends JpaRepository<Invoice, UUID>, JpaSpecificationExecutor<Invoice> {

    Optional<Invoice> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id = :id and i.tenantId = :t and i.hospitalId = :h")
    Optional<Invoice> lockById(@Param("id") UUID id, @Param("t") UUID t, @Param("h") UUID h);
    List<Invoice> findByTenantIdAndHospitalIdAndAdmissionId(UUID t, UUID h, UUID admissionId);

    List<Invoice> findByAccountIdOrderByCreatedAtAsc(UUID accountId);
}
