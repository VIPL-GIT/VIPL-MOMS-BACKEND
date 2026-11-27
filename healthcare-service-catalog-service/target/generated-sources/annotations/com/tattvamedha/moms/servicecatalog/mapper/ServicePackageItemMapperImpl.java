package com.tattvamedha.moms.servicecatalog.mapper;

import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageItemRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.ServicePackageItemResponse;
import com.tattvamedha.moms.servicecatalog.entity.HealthcareService;
import com.tattvamedha.moms.servicecatalog.entity.ServicePackage;
import com.tattvamedha.moms.servicecatalog.entity.ServicePackageItem;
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
public class ServicePackageItemMapperImpl implements ServicePackageItemMapper {

    @Override
    public ServicePackageItemResponse toResponse(ServicePackageItem entity) {
        if ( entity == null ) {
            return null;
        }

        UUID servicePackageId = null;
        UUID serviceId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        Integer quantity = null;
        String notes = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        servicePackageId = entityServicePackageId( entity );
        serviceId = entityServiceId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        quantity = entity.getQuantity();
        notes = entity.getNotes();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ServicePackageItemResponse servicePackageItemResponse = new ServicePackageItemResponse( id, tenantId, hospitalId, servicePackageId, serviceId, quantity, notes, createdAt, updatedAt, version );

        return servicePackageItemResponse;
    }

    @Override
    public ServicePackageItem toEntity(ServicePackageItemRequest request) {
        if ( request == null ) {
            return null;
        }

        ServicePackageItem servicePackageItem = new ServicePackageItem();

        servicePackageItem.setQuantity( request.quantity() );
        servicePackageItem.setNotes( request.notes() );

        return servicePackageItem;
    }

    @Override
    public void update(ServicePackageItemRequest request, ServicePackageItem entity) {
        if ( request == null ) {
            return;
        }

        entity.setQuantity( request.quantity() );
        entity.setNotes( request.notes() );
    }

    private UUID entityServicePackageId(ServicePackageItem servicePackageItem) {
        ServicePackage servicePackage = servicePackageItem.getServicePackage();
        if ( servicePackage == null ) {
            return null;
        }
        return servicePackage.getId();
    }

    private UUID entityServiceId(ServicePackageItem servicePackageItem) {
        HealthcareService service = servicePackageItem.getService();
        if ( service == null ) {
            return null;
        }
        return service.getId();
    }
}
