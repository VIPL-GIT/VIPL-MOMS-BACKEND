package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.PurchaseOrderLineResponse;
import com.tattvamedha.moms.inventory.entity.InventoryItem;
import com.tattvamedha.moms.inventory.entity.PurchaseOrder;
import com.tattvamedha.moms.inventory.entity.PurchaseOrderLine;
import java.math.BigDecimal;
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
public class PurchaseOrderLineMapperImpl implements PurchaseOrderLineMapper {

    @Override
    public PurchaseOrderLineResponse toResponse(PurchaseOrderLine entity) {
        if ( entity == null ) {
            return null;
        }

        UUID purchaseOrderId = null;
        UUID itemId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        Integer quantityOrdered = null;
        Integer quantityReceived = null;
        BigDecimal unitPrice = null;
        BigDecimal gstPercent = null;
        BigDecimal lineTotal = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        purchaseOrderId = entityPurchaseOrderId( entity );
        itemId = entityItemId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        quantityOrdered = entity.getQuantityOrdered();
        quantityReceived = entity.getQuantityReceived();
        unitPrice = entity.getUnitPrice();
        gstPercent = entity.getGstPercent();
        lineTotal = entity.getLineTotal();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PurchaseOrderLineResponse purchaseOrderLineResponse = new PurchaseOrderLineResponse( id, tenantId, hospitalId, purchaseOrderId, itemId, quantityOrdered, quantityReceived, unitPrice, gstPercent, lineTotal, createdAt, updatedAt, version );

        return purchaseOrderLineResponse;
    }

    private UUID entityPurchaseOrderId(PurchaseOrderLine purchaseOrderLine) {
        PurchaseOrder purchaseOrder = purchaseOrderLine.getPurchaseOrder();
        if ( purchaseOrder == null ) {
            return null;
        }
        return purchaseOrder.getId();
    }

    private UUID entityItemId(PurchaseOrderLine purchaseOrderLine) {
        InventoryItem item = purchaseOrderLine.getItem();
        if ( item == null ) {
            return null;
        }
        return item.getId();
    }
}
