package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.InventoryItemResponse;
import com.tattvamedha.moms.inventory.dto.request.InventoryItemRequest;
import com.tattvamedha.moms.inventory.entity.InventoryItem;
import org.mapstruct.*;

/** MapStruct mapper for Item. */
@Mapper(config = PlatformMapperConfig.class)
public interface InventoryItemMapper {

    
    InventoryItemResponse toResponse(InventoryItem entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "category", source = "category")
    @Mapping(target = "unitOfMeasure", source = "unitOfMeasure")
    @Mapping(target = "batchTracked", source = "batchTracked")
    @Mapping(target = "reorderLevel", source = "reorderLevel")
    @Mapping(target = "reorderQuantity", source = "reorderQuantity")
    @Mapping(target = "lastPurchasePrice", source = "lastPurchasePrice")
    @Mapping(target = "gstPercent", source = "gstPercent")
    @Mapping(target = "hsnCode", source = "hsnCode")
    InventoryItem toEntity(InventoryItemRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "category", source = "category")
    @Mapping(target = "unitOfMeasure", source = "unitOfMeasure")
    @Mapping(target = "batchTracked", source = "batchTracked")
    @Mapping(target = "reorderLevel", source = "reorderLevel")
    @Mapping(target = "reorderQuantity", source = "reorderQuantity")
    @Mapping(target = "lastPurchasePrice", source = "lastPurchasePrice")
    @Mapping(target = "gstPercent", source = "gstPercent")
    @Mapping(target = "hsnCode", source = "hsnCode")
    void update(InventoryItemRequest request, @MappingTarget InventoryItem entity);
}
