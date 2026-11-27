package com.tattvamedha.moms.servicecatalog.mapper;

import com.tattvamedha.moms.servicecatalog.dto.response.ServicePackageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageRequest;
import com.tattvamedha.moms.servicecatalog.entity.ServicePackage;
import org.mapstruct.*;

/** MapStruct mapper for Service package. */
@Mapper(config = PlatformMapperConfig.class)
public interface ServicePackageMapper {

    
    ServicePackageResponse toResponse(ServicePackage entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "packagePrice", source = "packagePrice")
    @Mapping(target = "taxPercent", source = "taxPercent")
    @Mapping(target = "validityDays", source = "validityDays")
    ServicePackage toEntity(ServicePackageRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "packagePrice", source = "packagePrice")
    @Mapping(target = "taxPercent", source = "taxPercent")
    @Mapping(target = "validityDays", source = "validityDays")
    void update(ServicePackageRequest request, @MappingTarget ServicePackage entity);
}
