package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.StockTransactionResponse;
import com.tattvamedha.moms.pharmacy.entity.MedicineBatch;
import com.tattvamedha.moms.pharmacy.entity.StockTransaction;
import com.tattvamedha.moms.pharmacy.entity.enums.StockTxnType;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:37:00+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class StockTransactionMapperImpl implements StockTransactionMapper {

    @Override
    public StockTransactionResponse toResponse(StockTransaction entity) {
        if ( entity == null ) {
            return null;
        }

        UUID batchId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        StockTxnType transactionType = null;
        Integer quantity = null;
        Integer balanceAfter = null;
        String referenceType = null;
        UUID referenceId = null;
        String reason = null;
        UUID performedBy = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        batchId = entityBatchId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        transactionType = entity.getTransactionType();
        quantity = entity.getQuantity();
        balanceAfter = entity.getBalanceAfter();
        referenceType = entity.getReferenceType();
        referenceId = entity.getReferenceId();
        reason = entity.getReason();
        performedBy = entity.getPerformedBy();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        StockTransactionResponse stockTransactionResponse = new StockTransactionResponse( id, tenantId, hospitalId, batchId, transactionType, quantity, balanceAfter, referenceType, referenceId, reason, performedBy, createdAt, updatedAt, version );

        return stockTransactionResponse;
    }

    private UUID entityBatchId(StockTransaction stockTransaction) {
        MedicineBatch batch = stockTransaction.getBatch();
        if ( batch == null ) {
            return null;
        }
        return batch.getId();
    }
}
