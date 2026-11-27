package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.StockMovementResponse;
import com.tattvamedha.moms.inventory.entity.StockBalance;
import com.tattvamedha.moms.inventory.entity.StockMovement;
import com.tattvamedha.moms.inventory.entity.enums.MovementType;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:39:07+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class StockMovementMapperImpl implements StockMovementMapper {

    @Override
    public StockMovementResponse toResponse(StockMovement entity) {
        if ( entity == null ) {
            return null;
        }

        UUID balanceId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        MovementType movementType = null;
        Integer quantity = null;
        Integer balanceAfter = null;
        String referenceType = null;
        UUID referenceId = null;
        UUID issuedToDepartmentId = null;
        String reason = null;
        UUID performedBy = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        balanceId = entityBalanceId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        movementType = entity.getMovementType();
        quantity = entity.getQuantity();
        balanceAfter = entity.getBalanceAfter();
        referenceType = entity.getReferenceType();
        referenceId = entity.getReferenceId();
        issuedToDepartmentId = entity.getIssuedToDepartmentId();
        reason = entity.getReason();
        performedBy = entity.getPerformedBy();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        StockMovementResponse stockMovementResponse = new StockMovementResponse( id, tenantId, hospitalId, balanceId, movementType, quantity, balanceAfter, referenceType, referenceId, issuedToDepartmentId, reason, performedBy, createdAt, updatedAt, version );

        return stockMovementResponse;
    }

    private UUID entityBalanceId(StockMovement stockMovement) {
        StockBalance balance = stockMovement.getBalance();
        if ( balance == null ) {
            return null;
        }
        return balance.getId();
    }
}
