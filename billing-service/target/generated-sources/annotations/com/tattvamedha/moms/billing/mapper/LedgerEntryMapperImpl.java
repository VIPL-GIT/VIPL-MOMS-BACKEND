package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.LedgerEntryResponse;
import com.tattvamedha.moms.billing.entity.LedgerEntry;
import com.tattvamedha.moms.billing.entity.enums.LedgerEntryType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:38:30+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class LedgerEntryMapperImpl implements LedgerEntryMapper {

    @Override
    public LedgerEntryResponse toResponse(LedgerEntry entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        LedgerEntryType entryType = null;
        UUID patientId = null;
        UUID invoiceId = null;
        String referenceType = null;
        UUID referenceId = null;
        BigDecimal debit = null;
        BigDecimal credit = null;
        String narration = null;
        Instant occurredAt = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        entryType = entity.getEntryType();
        patientId = entity.getPatientId();
        invoiceId = entity.getInvoiceId();
        referenceType = entity.getReferenceType();
        referenceId = entity.getReferenceId();
        debit = entity.getDebit();
        credit = entity.getCredit();
        narration = entity.getNarration();
        occurredAt = entity.getOccurredAt();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        LedgerEntryResponse ledgerEntryResponse = new LedgerEntryResponse( id, tenantId, hospitalId, entryType, patientId, invoiceId, referenceType, referenceId, debit, credit, narration, occurredAt, createdAt, updatedAt, version );

        return ledgerEntryResponse;
    }
}
