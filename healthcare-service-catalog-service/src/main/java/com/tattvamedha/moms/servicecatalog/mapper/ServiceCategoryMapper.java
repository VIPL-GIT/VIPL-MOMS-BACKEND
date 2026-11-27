package com.tattvamedha.moms.servicecatalog.mapper;

import com.tattvamedha.moms.servicecatalog.dto.response.ServiceCategoryResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.ServiceCategoryRequest;
import com.tattvamedha.moms.servicecatalog.entity.ServiceCategory;
import org.mapstruct.*;

/** MapStruct mapper for Service category. */
@Mapper(config = PlatformMapperConfig.class)
public interface ServiceCategoryMapper {

    
    ServiceCategoryResponse toResponse(ServiceCategory entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "description", source = "description")
    ServiceCategory toEntity(ServiceCategoryRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "description", source = "description")
    void update(ServiceCategoryRequest request, @MappingTarget ServiceCategory entity);
}
