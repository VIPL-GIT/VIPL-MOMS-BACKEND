package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.MedicineBatchResponse;
import com.tattvamedha.moms.pharmacy.entity.MedicineBatch;
import com.tattvamedha.moms.pharmacy.entity.PharmacyStore;
import com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:36:58+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class MedicineBatchMapperImpl implements MedicineBatchMapper {

    @Override
    public MedicineBatchResponse toResponse(MedicineBatch entity) {
        if ( entity == null ) {
            return null;
        }

        UUID storeId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID medicineId = null;
        String medicineName = null;
        String batchNumber = null;
        LocalDate expiryDate = null;
        Integer quantityOnHand = null;
        BigDecimal unitCost = null;
        BigDecimal mrp = null;
        BigDecimal sellingPrice = null;
        BigDecimal gstPercent = null;
        String supplierName = null;
        Instant receivedAt = null;
        BatchStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        storeId = entityStoreId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        medicineId = entity.getMedicineId();
        medicineName = entity.getMedicineName();
        batchNumber = entity.getBatchNumber();
        expiryDate = entity.getExpiryDate();
        quantityOnHand = entity.getQuantityOnHand();
        unitCost = entity.getUnitCost();
        mrp = entity.getMrp();
        sellingPrice = entity.getSellingPrice();
        gstPercent = entity.getGstPercent();
        supplierName = entity.getSupplierName();
        receivedAt = entity.getReceivedAt();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        MedicineBatchResponse medicineBatchResponse = new MedicineBatchResponse( id, tenantId, hospitalId, storeId, medicineId, medicineName, batchNumber, expiryDate, quantityOnHand, unitCost, mrp, sellingPrice, gstPercent, supplierName, receivedAt, status, createdAt, updatedAt, version );

        return medicineBatchResponse;
    }

    private UUID entityStoreId(MedicineBatch medicineBatch) {
        PharmacyStore store = medicineBatch.getStore();
        if ( store == null ) {
            return null;
        }
        return store.getId();
    }
}
