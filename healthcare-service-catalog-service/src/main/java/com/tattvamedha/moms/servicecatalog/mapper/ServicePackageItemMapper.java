package com.tattvamedha.moms.servicecatalog.mapper;

import com.tattvamedha.moms.servicecatalog.dto.response.ServicePackageItemResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageItemRequest;
import com.tattvamedha.moms.servicecatalog.entity.ServicePackageItem;
import org.mapstruct.*;

/** MapStruct mapper for Package item. */
@Mapper(config = PlatformMapperConfig.class)
public interface ServicePackageItemMapper {

    @Mapping(target = "servicePackageId", source = "servicePackage.id")
    @Mapping(target = "serviceId", source = "service.id")
    ServicePackageItemResponse toResponse(ServicePackageItem entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "quantity", source = "quantity")
    @Mapping(target = "notes", source = "notes")
    ServicePackageItem toEntity(ServicePackageItemRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "quantity", source = "quantity")
    @Mapping(target = "notes", source = "notes")
    void update(ServicePackageItemRequest request, @MappingTarget ServicePackageItem entity);
}
