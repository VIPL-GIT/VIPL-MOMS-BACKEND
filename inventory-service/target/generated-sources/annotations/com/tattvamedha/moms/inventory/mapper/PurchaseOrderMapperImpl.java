package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.PurchaseOrderResponse;
import com.tattvamedha.moms.inventory.entity.InventoryStore;
import com.tattvamedha.moms.inventory.entity.PurchaseOrder;
import com.tattvamedha.moms.inventory.entity.PurchaseRequisition;
import com.tattvamedha.moms.inventory.entity.Supplier;
import com.tattvamedha.moms.inventory.entity.enums.PurchaseOrderStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:39:07+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class PurchaseOrderMapperImpl implements PurchaseOrderMapper {

    @Override
    public PurchaseOrderResponse toResponse(PurchaseOrder entity) {
        if ( entity == null ) {
            return null;
        }

        UUID supplierId = null;
        UUID storeId = null;
        UUID requisitionId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String poNumber = null;
        LocalDate expectedDeliveryDate = null;
        PurchaseOrderStatus status = null;
        BigDecimal subtotal = null;
        BigDecimal taxAmount = null;
        BigDecimal totalAmount = null;
        UUID createdByStaff = null;
        UUID approvedBy = null;
        Instant approvedAt = null;
        Instant sentAt = null;
        String cancellationReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        supplierId = entitySupplierId( entity );
        storeId = entityStoreId( entity );
        requisitionId = entityRequisitionId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        poNumber = entity.getPoNumber();
        expectedDeliveryDate = entity.getExpectedDeliveryDate();
        status = entity.getStatus();
        subtotal = entity.getSubtotal();
        taxAmount = entity.getTaxAmount();
        totalAmount = entity.getTotalAmount();
        createdByStaff = entity.getCreatedByStaff();
        approvedBy = entity.getApprovedBy();
        approvedAt = entity.getApprovedAt();
        sentAt = entity.getSentAt();
        cancellationReason = entity.getCancellationReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PurchaseOrderResponse purchaseOrderResponse = new PurchaseOrderResponse( id, tenantId, hospitalId, poNumber, supplierId, storeId, requisitionId, expectedDeliveryDate, status, subtotal, taxAmount, totalAmount, createdByStaff, approvedBy, approvedAt, sentAt, cancellationReason, createdAt, updatedAt, version );

        return purchaseOrderResponse;
    }

    private UUID entitySupplierId(PurchaseOrder purchaseOrder) {
        Supplier supplier = purchaseOrder.getSupplier();
        if ( supplier == null ) {
            return null;
        }
        return supplier.getId();
    }

    private UUID entityStoreId(PurchaseOrder purchaseOrder) {
        InventoryStore store = purchaseOrder.getStore();
        if ( store == null ) {
            return null;
        }
        return store.getId();
    }

    private UUID entityRequisitionId(PurchaseOrder purchaseOrder) {
        PurchaseRequisition requisition = purchaseOrder.getRequisition();
        if ( requisition == null ) {
            return null;
        }
        return requisition.getId();
    }
}
