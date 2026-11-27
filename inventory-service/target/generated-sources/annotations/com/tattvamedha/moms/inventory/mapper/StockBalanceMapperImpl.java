package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.StockBalanceResponse;
import com.tattvamedha.moms.inventory.entity.InventoryItem;
import com.tattvamedha.moms.inventory.entity.InventoryStore;
import com.tattvamedha.moms.inventory.entity.StockBalance;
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
public class StockBalanceMapperImpl implements StockBalanceMapper {

    @Override
    public StockBalanceResponse toResponse(StockBalance entity) {
        if ( entity == null ) {
            return null;
        }

        UUID storeId = null;
        UUID itemId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String batchNumber = null;
        LocalDate expiryDate = null;
        Integer quantity = null;
        BigDecimal unitCost = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        storeId = entityStoreId( entity );
        itemId = entityItemId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        batchNumber = entity.getBatchNumber();
        expiryDate = entity.getExpiryDate();
        quantity = entity.getQuantity();
        unitCost = entity.getUnitCost();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        StockBalanceResponse stockBalanceResponse = new StockBalanceResponse( id, tenantId, hospitalId, storeId, itemId, batchNumber, expiryDate, quantity, unitCost, createdAt, updatedAt, version );

        return stockBalanceResponse;
    }

    private UUID entityStoreId(StockBalance stockBalance) {
        InventoryStore store = stockBalance.getStore();
        if ( store == null ) {
            return null;
        }
        return store.getId();
    }

    private UUID entityItemId(StockBalance stockBalance) {
        InventoryItem item = stockBalance.getItem();
        if ( item == null ) {
            return null;
        }
        return item.getId();
    }
}
