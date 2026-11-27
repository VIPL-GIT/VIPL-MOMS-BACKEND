package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.entity.LedgerEntry;
import com.tattvamedha.moms.billing.entity.enums.LedgerEntryType;
import com.tattvamedha.moms.billing.repository.LedgerEntryRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes append-only ledger entries inside the business transaction. */
@Component
@RequiredArgsConstructor
public class LedgerWriter {

    private final LedgerEntryRepository ledger;

    @Transactional(propagation = Propagation.MANDATORY)
    public void debit(UUID tenantId, UUID hospitalId, LedgerEntryType type, UUID patientId, UUID invoiceId,
                      String refType, UUID refId, BigDecimal amount, String narration) {
        write(tenantId, hospitalId, type, patientId, invoiceId, refType, refId, amount, BigDecimal.ZERO, narration);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void credit(UUID tenantId, UUID hospitalId, LedgerEntryType type, UUID patientId, UUID invoiceId,
                       String refType, UUID refId, BigDecimal amount, String narration) {
        write(tenantId, hospitalId, type, patientId, invoiceId, refType, refId, BigDecimal.ZERO, amount, narration);
    }

    private void write(UUID tenantId, UUID hospitalId, LedgerEntryType type, UUID patientId, UUID invoiceId,
                       String refType, UUID refId, BigDecimal debit, BigDecimal credit, String narration) {
        if (debit.signum() == 0 && credit.signum() == 0) {
            return;
        }
        LedgerEntry e = new LedgerEntry();
        e.setTenantId(tenantId);
        e.setHospitalId(hospitalId);
        e.setEntryType(type);
        e.setPatientId(patientId);
        e.setInvoiceId(invoiceId);
        e.setReferenceType(refType);
        e.setReferenceId(refId);
        e.setDebit(debit.abs());
        e.setCredit(credit.abs());
        e.setNarration(narration);
        e.setOccurredAt(Instant.now());
        ledger.save(e);
    }
}
