package com.tattvamedha.moms.billing.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.tattvamedha.moms.billing.entity.CreditNote;

public interface CreditNoteRepository extends JpaRepository<CreditNote, UUID> {

    Optional<CreditNote> findByIdAndTenantIdAndHospitalId(UUID id, UUID tenantId, UUID hospitalId);

    List<CreditNote> findByAccountIdOrderByIssuedAtAsc(UUID accountId);

    List<CreditNote> findByInvoiceIdOrderByIssuedAtAsc(UUID invoiceId);
}
