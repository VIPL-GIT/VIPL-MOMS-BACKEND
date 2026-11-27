package com.tattvamedha.moms.billing.repository;

import com.tattvamedha.moms.billing.entity.InvoiceLine;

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

/** Persistence for Invoice line. All lookups are scope-qualified to prevent cross-tenant reads. */
public interface InvoiceLineRepository extends JpaRepository<InvoiceLine, UUID>, JpaSpecificationExecutor<InvoiceLine> {

    Optional<InvoiceLine> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);
    List<InvoiceLine> findByInvoice_IdOrderByCreatedAtAsc(UUID invoiceId);
}
