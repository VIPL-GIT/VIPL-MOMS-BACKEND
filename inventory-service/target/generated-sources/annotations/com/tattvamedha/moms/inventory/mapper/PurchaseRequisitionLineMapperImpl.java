package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.PurchaseRequisitionLineResponse;
import com.tattvamedha.moms.inventory.entity.InventoryItem;
import com.tattvamedha.moms.inventory.entity.PurchaseRequisition;
import com.tattvamedha.moms.inventory.entity.PurchaseRequisitionLine;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:39:08+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class PurchaseRequisitionLineMapperImpl implements PurchaseRequisitionLineMapper {

    @Override
    public PurchaseRequisitionLineResponse toResponse(PurchaseRequisitionLine entity) {
        if ( entity == null ) {
            return null;
        }

        UUID requisitionId = null;
        UUID itemId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        Integer quantity = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        requisitionId = entityRequisitionId( entity );
        itemId = entityItemId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        quantity = entity.getQuantity();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PurchaseRequisitionLineResponse purchaseRequisitionLineResponse = new PurchaseRequisitionLineResponse( id, tenantId, hospitalId, requisitionId, itemId, quantity, createdAt, updatedAt, version );

        return purchaseRequisitionLineResponse;
    }

    private UUID entityRequisitionId(PurchaseRequisitionLine purchaseRequisitionLine) {
        PurchaseRequisition requisition = purchaseRequisitionLine.getRequisition();
        if ( requisition == null ) {
            return null;
        }
        return requisition.getId();
    }

    private UUID entityItemId(PurchaseRequisitionLine purchaseRequisitionLine) {
        InventoryItem item = purchaseRequisitionLine.getItem();
        if ( item == null ) {
            return null;
        }
        return item.getId();
    }
}
