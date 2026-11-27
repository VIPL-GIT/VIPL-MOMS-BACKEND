package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.request.PharmacyStoreRequest;
import com.tattvamedha.moms.pharmacy.dto.response.PharmacyStoreResponse;
import com.tattvamedha.moms.pharmacy.entity.PharmacyStore;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreStatus;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreType;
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
public class PharmacyStoreMapperImpl implements PharmacyStoreMapper {

    @Override
    public PharmacyStoreResponse toResponse(PharmacyStore entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        StoreType storeType = null;
        String location = null;
        String drugLicenseNumber = null;
        StoreStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        storeType = entity.getStoreType();
        location = entity.getLocation();
        drugLicenseNumber = entity.getDrugLicenseNumber();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PharmacyStoreResponse pharmacyStoreResponse = new PharmacyStoreResponse( id, tenantId, hospitalId, code, name, storeType, location, drugLicenseNumber, status, createdAt, updatedAt, version );

        return pharmacyStoreResponse;
    }

    @Override
    public PharmacyStore toEntity(PharmacyStoreRequest request) {
        if ( request == null ) {
            return null;
        }

        PharmacyStore pharmacyStore = new PharmacyStore();

        pharmacyStore.setCode( request.code() );
        pharmacyStore.setName( request.name() );
        pharmacyStore.setStoreType( request.storeType() );
        pharmacyStore.setLocation( request.location() );
        pharmacyStore.setDrugLicenseNumber( request.drugLicenseNumber() );

        return pharmacyStore;
    }

    @Override
    public void update(PharmacyStoreRequest request, PharmacyStore entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setStoreType( request.storeType() );
        entity.setLocation( request.location() );
        entity.setDrugLicenseNumber( request.drugLicenseNumber() );
    }
}
