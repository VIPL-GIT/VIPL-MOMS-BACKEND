package com.tattvamedha.moms.servicecatalog.mapper;

import com.tattvamedha.moms.servicecatalog.dto.request.HealthcareServiceRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.HealthcareServiceResponse;
import com.tattvamedha.moms.servicecatalog.entity.HealthcareService;
import com.tattvamedha.moms.servicecatalog.entity.ServiceCategory;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.ServiceType;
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
public class HealthcareServiceMapperImpl implements HealthcareServiceMapper {

    @Override
    public HealthcareServiceResponse toResponse(HealthcareService entity) {
        if ( entity == null ) {
            return null;
        }

        UUID categoryId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        ServiceType serviceType = null;
        UUID departmentId = null;
        String description = null;
        BigDecimal basePrice = null;
        BigDecimal taxPercent = null;
        String hsnSacCode = null;
        Integer durationMinutes = null;
        boolean requiresAppointment = false;
        boolean requiresConsent = false;
        boolean discountAllowed = false;
        CatalogStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        categoryId = entityCategoryId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        serviceType = entity.getServiceType();
        departmentId = entity.getDepartmentId();
        description = entity.getDescription();
        basePrice = entity.getBasePrice();
        taxPercent = entity.getTaxPercent();
        hsnSacCode = entity.getHsnSacCode();
        durationMinutes = entity.getDurationMinutes();
        requiresAppointment = entity.isRequiresAppointment();
        requiresConsent = entity.isRequiresConsent();
        discountAllowed = entity.isDiscountAllowed();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        HealthcareServiceResponse healthcareServiceResponse = new HealthcareServiceResponse( id, tenantId, hospitalId, code, name, categoryId, serviceType, departmentId, description, basePrice, taxPercent, hsnSacCode, durationMinutes, requiresAppointment, requiresConsent, discountAllowed, status, createdAt, updatedAt, version );

        return healthcareServiceResponse;
    }

    @Override
    public HealthcareService toEntity(HealthcareServiceRequest request) {
        if ( request == null ) {
            return null;
        }

        HealthcareService healthcareService = new HealthcareService();

        healthcareService.setCode( request.code() );
        healthcareService.setName( request.name() );
        healthcareService.setServiceType( request.serviceType() );
        healthcareService.setDepartmentId( request.departmentId() );
        healthcareService.setDescription( request.description() );
        healthcareService.setBasePrice( request.basePrice() );
        healthcareService.setTaxPercent( request.taxPercent() );
        healthcareService.setHsnSacCode( request.hsnSacCode() );
        healthcareService.setDurationMinutes( request.durationMinutes() );
        if ( request.requiresAppointment() != null ) {
            healthcareService.setRequiresAppointment( request.requiresAppointment() );
        }
        if ( request.requiresConsent() != null ) {
            healthcareService.setRequiresConsent( request.requiresConsent() );
        }
        if ( request.discountAllowed() != null ) {
            healthcareService.setDiscountAllowed( request.discountAllowed() );
        }

        return healthcareService;
    }

    @Override
    public void update(HealthcareServiceRequest request, HealthcareService entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setServiceType( request.serviceType() );
        entity.setDepartmentId( request.departmentId() );
        entity.setDescription( request.description() );
        entity.setBasePrice( request.basePrice() );
        entity.setTaxPercent( request.taxPercent() );
        entity.setHsnSacCode( request.hsnSacCode() );
        entity.setDurationMinutes( request.durationMinutes() );
        if ( request.requiresAppointment() != null ) {
            entity.setRequiresAppointment( request.requiresAppointment() );
        }
        if ( request.requiresConsent() != null ) {
            entity.setRequiresConsent( request.requiresConsent() );
        }
        if ( request.discountAllowed() != null ) {
            entity.setDiscountAllowed( request.discountAllowed() );
        }
    }

    private UUID entityCategoryId(HealthcareService healthcareService) {
        ServiceCategory category = healthcareService.getCategory();
        if ( category == null ) {
            return null;
        }
        return category.getId();
    }
}
