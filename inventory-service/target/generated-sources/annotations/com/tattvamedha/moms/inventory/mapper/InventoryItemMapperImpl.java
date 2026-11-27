package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.request.InventoryItemRequest;
import com.tattvamedha.moms.inventory.dto.response.InventoryItemResponse;
import com.tattvamedha.moms.inventory.entity.InventoryItem;
import com.tattvamedha.moms.inventory.entity.enums.ItemCategory;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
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
public class InventoryItemMapperImpl implements InventoryItemMapper {

    @Override
    public InventoryItemResponse toResponse(InventoryItem entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        ItemCategory category = null;
        String unitOfMeasure = null;
        boolean batchTracked = false;
        Integer reorderLevel = null;
        Integer reorderQuantity = null;
        BigDecimal lastPurchasePrice = null;
        BigDecimal gstPercent = null;
        String hsnCode = null;
        MasterStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;
        UUID imageFileId = null;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        category = entity.getCategory();
        unitOfMeasure = entity.getUnitOfMeasure();
        batchTracked = entity.isBatchTracked();
        reorderLevel = entity.getReorderLevel();
        reorderQuantity = entity.getReorderQuantity();
        lastPurchasePrice = entity.getLastPurchasePrice();
        gstPercent = entity.getGstPercent();
        hsnCode = entity.getHsnCode();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();
        imageFileId = entity.getImageFileId();

        InventoryItemResponse inventoryItemResponse = new InventoryItemResponse( id, tenantId, hospitalId, code, name, category, unitOfMeasure, batchTracked, reorderLevel, reorderQuantity, lastPurchasePrice, gstPercent, hsnCode, status, createdAt, updatedAt, version, imageFileId );

        return inventoryItemResponse;
    }

    @Override
    public InventoryItem toEntity(InventoryItemRequest request) {
        if ( request == null ) {
            return null;
        }

        InventoryItem inventoryItem = new InventoryItem();

        inventoryItem.setCode( request.code() );
        inventoryItem.setName( request.name() );
        inventoryItem.setCategory( request.category() );
        inventoryItem.setUnitOfMeasure( request.unitOfMeasure() );
        if ( request.batchTracked() != null ) {
            inventoryItem.setBatchTracked( request.batchTracked() );
        }
        inventoryItem.setReorderLevel( request.reorderLevel() );
        inventoryItem.setReorderQuantity( request.reorderQuantity() );
        inventoryItem.setLastPurchasePrice( request.lastPurchasePrice() );
        inventoryItem.setGstPercent( request.gstPercent() );
        inventoryItem.setHsnCode( request.hsnCode() );

        return inventoryItem;
    }

    @Override
    public void update(InventoryItemRequest request, InventoryItem entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setCategory( request.category() );
        entity.setUnitOfMeasure( request.unitOfMeasure() );
        if ( request.batchTracked() != null ) {
            entity.setBatchTracked( request.batchTracked() );
        }
        entity.setReorderLevel( request.reorderLevel() );
        entity.setReorderQuantity( request.reorderQuantity() );
        entity.setLastPurchasePrice( request.lastPurchasePrice() );
        entity.setGstPercent( request.gstPercent() );
        entity.setHsnCode( request.hsnCode() );
    }
}
