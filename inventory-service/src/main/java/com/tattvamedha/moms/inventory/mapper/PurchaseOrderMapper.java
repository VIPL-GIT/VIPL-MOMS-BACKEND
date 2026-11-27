package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.PurchaseOrderResponse;

import com.tattvamedha.moms.inventory.entity.PurchaseOrder;
import org.mapstruct.*;

/** MapStruct mapper for Purchase order. */
@Mapper(config = PlatformMapperConfig.class)
public interface PurchaseOrderMapper {

    @Mapping(target = "supplierId", source = "supplier.id")
    @Mapping(target = "storeId", source = "store.id")
    @Mapping(target = "requisitionId", source = "requisition.id")
    PurchaseOrderResponse toResponse(PurchaseOrder entity);
}
