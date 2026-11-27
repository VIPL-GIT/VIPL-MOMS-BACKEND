package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.InventoryStoreResponse;
import com.tattvamedha.moms.inventory.dto.request.InventoryStoreRequest;
import com.tattvamedha.moms.inventory.entity.InventoryStore;
import org.mapstruct.*;

/** MapStruct mapper for Store. */
@Mapper(config = PlatformMapperConfig.class)
public interface InventoryStoreMapper {

    
    InventoryStoreResponse toResponse(InventoryStore entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "departmentId", source = "departmentId")
    @Mapping(target = "centralStore", source = "centralStore")
    InventoryStore toEntity(InventoryStoreRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "departmentId", source = "departmentId")
    @Mapping(target = "centralStore", source = "centralStore")
    void update(InventoryStoreRequest request, @MappingTarget InventoryStore entity);
}
