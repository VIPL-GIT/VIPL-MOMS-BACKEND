package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.GoodsReceiptResponse;
import com.tattvamedha.moms.inventory.entity.GoodsReceipt;
import com.tattvamedha.moms.inventory.entity.PurchaseOrder;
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
public class GoodsReceiptMapperImpl implements GoodsReceiptMapper {

    @Override
    public GoodsReceiptResponse toResponse(GoodsReceipt entity) {
        if ( entity == null ) {
            return null;
        }

        UUID purchaseOrderId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String grnNumber = null;
        String supplierInvoiceNumber = null;
        LocalDate supplierInvoiceDate = null;
        Instant receivedAt = null;
        UUID receivedBy = null;
        String remarks = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        purchaseOrderId = entityPurchaseOrderId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        grnNumber = entity.getGrnNumber();
        supplierInvoiceNumber = entity.getSupplierInvoiceNumber();
        supplierInvoiceDate = entity.getSupplierInvoiceDate();
        receivedAt = entity.getReceivedAt();
        receivedBy = entity.getReceivedBy();
        remarks = entity.getRemarks();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        GoodsReceiptResponse goodsReceiptResponse = new GoodsReceiptResponse( id, tenantId, hospitalId, grnNumber, purchaseOrderId, supplierInvoiceNumber, supplierInvoiceDate, receivedAt, receivedBy, remarks, createdAt, updatedAt, version );

        return goodsReceiptResponse;
    }

    private UUID entityPurchaseOrderId(GoodsReceipt goodsReceipt) {
        PurchaseOrder purchaseOrder = goodsReceipt.getPurchaseOrder();
        if ( purchaseOrder == null ) {
            return null;
        }
        return purchaseOrder.getId();
    }
}
