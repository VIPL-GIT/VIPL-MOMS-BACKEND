package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.AssetResponse;
import com.tattvamedha.moms.inventory.dto.request.AssetRequest;
import com.tattvamedha.moms.inventory.entity.Asset;
import org.mapstruct.*;

/** MapStruct mapper for Asset. */
@Mapper(config = PlatformMapperConfig.class)
public interface AssetMapper {

    
    AssetResponse toResponse(Asset entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "assetTag", source = "assetTag")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "category", source = "category")
    @Mapping(target = "manufacturer", source = "manufacturer")
    @Mapping(target = "model", source = "model")
    @Mapping(target = "serialNumber", source = "serialNumber")
    @Mapping(target = "departmentId", source = "departmentId")
    @Mapping(target = "location", source = "location")
    @Mapping(target = "purchaseDate", source = "purchaseDate")
    @Mapping(target = "purchaseCost", source = "purchaseCost")
    @Mapping(target = "warrantyUntil", source = "warrantyUntil")
    @Mapping(target = "amcVendor", source = "amcVendor")
    @Mapping(target = "amcUntil", source = "amcUntil")
    @Mapping(target = "nextMaintenanceDate", source = "nextMaintenanceDate")
    @Mapping(target = "calibrationDueDate", source = "calibrationDueDate")
    Asset toEntity(AssetRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "category", source = "category")
    @Mapping(target = "manufacturer", source = "manufacturer")
    @Mapping(target = "model", source = "model")
    @Mapping(target = "serialNumber", source = "serialNumber")
    @Mapping(target = "departmentId", source = "departmentId")
    @Mapping(target = "location", source = "location")
    @Mapping(target = "purchaseDate", source = "purchaseDate")
    @Mapping(target = "purchaseCost", source = "purchaseCost")
    @Mapping(target = "warrantyUntil", source = "warrantyUntil")
    @Mapping(target = "amcVendor", source = "amcVendor")
    @Mapping(target = "amcUntil", source = "amcUntil")
    @Mapping(target = "nextMaintenanceDate", source = "nextMaintenanceDate")
    @Mapping(target = "calibrationDueDate", source = "calibrationDueDate")
    void update(AssetRequest request, @MappingTarget Asset entity);
}
