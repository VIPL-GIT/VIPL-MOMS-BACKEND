package com.tattvamedha.moms.servicecatalog.mapper;

import com.tattvamedha.moms.servicecatalog.dto.request.ServiceCategoryRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.ServiceCategoryResponse;
import com.tattvamedha.moms.servicecatalog.entity.ServiceCategory;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:35:41+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class ServiceCategoryMapperImpl implements ServiceCategoryMapper {

    @Override
    public ServiceCategoryResponse toResponse(ServiceCategory entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        String description = null;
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
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ServiceCategoryResponse serviceCategoryResponse = new ServiceCategoryResponse( id, tenantId, hospitalId, code, name, description, status, createdAt, updatedAt, version );

        return serviceCategoryResponse;
    }

    @Override
    public ServiceCategory toEntity(ServiceCategoryRequest request) {
        if ( request == null ) {
            return null;
        }

        ServiceCategory serviceCategory = new ServiceCategory();

        serviceCategory.setCode( request.code() );
        serviceCategory.setName( request.name() );
        serviceCategory.setDescription( request.description() );

        return serviceCategory;
    }

    @Override
    public void update(ServiceCategoryRequest request, ServiceCategory entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setDescription( request.description() );
    }
}
