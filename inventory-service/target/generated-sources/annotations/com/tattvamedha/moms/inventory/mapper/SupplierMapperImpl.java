package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.request.SupplierRequest;
import com.tattvamedha.moms.inventory.dto.response.SupplierResponse;
import com.tattvamedha.moms.inventory.entity.Supplier;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:39:06+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class SupplierMapperImpl implements SupplierMapper {

    @Override
    public SupplierResponse toResponse(Supplier entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        String gstin = null;
        String drugLicenseNumber = null;
        String contactPerson = null;
        String mobile = null;
        String email = null;
        String address = null;
        Integer paymentTermsDays = null;
        MasterStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        gstin = entity.getGstin();
        drugLicenseNumber = entity.getDrugLicenseNumber();
        contactPerson = entity.getContactPerson();
        mobile = entity.getMobile();
        email = entity.getEmail();
        address = entity.getAddress();
        paymentTermsDays = entity.getPaymentTermsDays();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        SupplierResponse supplierResponse = new SupplierResponse( id, tenantId, hospitalId, code, name, gstin, drugLicenseNumber, contactPerson, mobile, email, address, paymentTermsDays, status, createdAt, updatedAt, version );

        return supplierResponse;
    }

    @Override
    public Supplier toEntity(SupplierRequest request) {
        if ( request == null ) {
            return null;
        }

        Supplier supplier = new Supplier();

        supplier.setCode( request.code() );
        supplier.setName( request.name() );
        supplier.setGstin( request.gstin() );
        supplier.setDrugLicenseNumber( request.drugLicenseNumber() );
        supplier.setContactPerson( request.contactPerson() );
        supplier.setMobile( request.mobile() );
        supplier.setEmail( request.email() );
        supplier.setAddress( request.address() );
        supplier.setPaymentTermsDays( request.paymentTermsDays() );

        return supplier;
    }

    @Override
    public void update(SupplierRequest request, Supplier entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setGstin( request.gstin() );
        entity.setDrugLicenseNumber( request.drugLicenseNumber() );
        entity.setContactPerson( request.contactPerson() );
        entity.setMobile( request.mobile() );
        entity.setEmail( request.email() );
        entity.setAddress( request.address() );
        entity.setPaymentTermsDays( request.paymentTermsDays() );
    }
}
