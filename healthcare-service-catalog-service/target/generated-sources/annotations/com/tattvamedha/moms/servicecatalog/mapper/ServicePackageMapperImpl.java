package com.tattvamedha.moms.servicecatalog.mapper;

import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.ServicePackageResponse;
import com.tattvamedha.moms.servicecatalog.entity.ServicePackage;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:35:40+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class ServicePackageMapperImpl implements ServicePackageMapper {

    @Override
    public ServicePackageResponse toResponse(ServicePackage entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        String description = null;
        BigDecimal packagePrice = null;
        BigDecimal taxPercent = null;
        Integer validityDays = null;
        CatalogStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        description = entity.getDescription();
        packagePrice = entity.getPackagePrice();
        taxPercent = entity.getTaxPercent();
        validityDays = entity.getValidityDays();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ServicePackageResponse servicePackageResponse = new ServicePackageResponse( id, tenantId, hospitalId, code, name, description, packagePrice, taxPercent, validityDays, status, createdAt, updatedAt, version );

        return servicePackageResponse;
    }

    @Override
    public ServicePackage toEntity(ServicePackageRequest request) {
        if ( request == null ) {
            return null;
        }

        ServicePackage servicePackage = new ServicePackage();

        servicePackage.setCode( request.code() );
        servicePackage.setName( request.name() );
        servicePackage.setDescription( request.description() );
        servicePackage.setPackagePrice( request.packagePrice() );
        servicePackage.setTaxPercent( request.taxPercent() );
        servicePackage.setValidityDays( request.validityDays() );

        return servicePackage;
    }

    @Override
    public void update(ServicePackageRequest request, ServicePackage entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setDescription( request.description() );
        entity.setPackagePrice( request.packagePrice() );
        entity.setTaxPercent( request.taxPercent() );
        entity.setValidityDays( request.validityDays() );
    }
}
