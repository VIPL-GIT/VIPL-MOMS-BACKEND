package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.request.StockPolicyRequest;
import com.tattvamedha.moms.pharmacy.dto.response.StockPolicyResponse;
import com.tattvamedha.moms.pharmacy.entity.PharmacyStore;
import com.tattvamedha.moms.pharmacy.entity.StockPolicy;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:36:59+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class StockPolicyMapperImpl implements StockPolicyMapper {

    @Override
    public StockPolicyResponse toResponse(StockPolicy entity) {
        if ( entity == null ) {
            return null;
        }

        UUID storeId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID medicineId = null;
        String medicineName = null;
        Integer reorderLevel = null;
        Integer maximumLevel = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        storeId = entityStoreId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        medicineId = entity.getMedicineId();
        medicineName = entity.getMedicineName();
        reorderLevel = entity.getReorderLevel();
        maximumLevel = entity.getMaximumLevel();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        StockPolicyResponse stockPolicyResponse = new StockPolicyResponse( id, tenantId, hospitalId, storeId, medicineId, medicineName, reorderLevel, maximumLevel, createdAt, updatedAt, version );

        return stockPolicyResponse;
    }

    @Override
    public StockPolicy toEntity(StockPolicyRequest request) {
        if ( request == null ) {
            return null;
        }

        StockPolicy stockPolicy = new StockPolicy();

        stockPolicy.setMedicineId( request.medicineId() );
        stockPolicy.setMedicineName( request.medicineName() );
        stockPolicy.setReorderLevel( request.reorderLevel() );
        stockPolicy.setMaximumLevel( request.maximumLevel() );

        return stockPolicy;
    }

    @Override
    public void update(StockPolicyRequest request, StockPolicy entity) {
        if ( request == null ) {
            return;
        }

        entity.setMedicineName( request.medicineName() );
        entity.setReorderLevel( request.reorderLevel() );
        entity.setMaximumLevel( request.maximumLevel() );
    }

    private UUID entityStoreId(StockPolicy stockPolicy) {
        PharmacyStore store = stockPolicy.getStore();
        if ( store == null ) {
            return null;
        }
        return store.getId();
    }
}
