package com.tattvamedha.moms.servicecatalog.mapper;

import com.tattvamedha.moms.servicecatalog.dto.response.HealthcareServiceResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.HealthcareServiceRequest;
import com.tattvamedha.moms.servicecatalog.entity.HealthcareService;
import org.mapstruct.*;

/** MapStruct mapper for Healthcare service. */
@Mapper(config = PlatformMapperConfig.class)
public interface HealthcareServiceMapper {

    @Mapping(target = "categoryId", source = "category.id")
    HealthcareServiceResponse toResponse(HealthcareService entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "serviceType", source = "serviceType")
    @Mapping(target = "departmentId", source = "departmentId")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "basePrice", source = "basePrice")
    @Mapping(target = "taxPercent", source = "taxPercent")
    @Mapping(target = "hsnSacCode", source = "hsnSacCode")
    @Mapping(target = "durationMinutes", source = "durationMinutes")
    @Mapping(target = "requiresAppointment", source = "requiresAppointment")
    @Mapping(target = "requiresConsent", source = "requiresConsent")
    @Mapping(target = "discountAllowed", source = "discountAllowed")
    HealthcareService toEntity(HealthcareServiceRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "serviceType", source = "serviceType")
    @Mapping(target = "departmentId", source = "departmentId")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "basePrice", source = "basePrice")
    @Mapping(target = "taxPercent", source = "taxPercent")
    @Mapping(target = "hsnSacCode", source = "hsnSacCode")
    @Mapping(target = "durationMinutes", source = "durationMinutes")
    @Mapping(target = "requiresAppointment", source = "requiresAppointment")
    @Mapping(target = "requiresConsent", source = "requiresConsent")
    @Mapping(target = "discountAllowed", source = "discountAllowed")
    void update(HealthcareServiceRequest request, @MappingTarget HealthcareService entity);
}
