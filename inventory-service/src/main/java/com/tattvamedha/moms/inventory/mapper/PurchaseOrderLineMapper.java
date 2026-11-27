package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.PurchaseOrderLineResponse;

import com.tattvamedha.moms.inventory.entity.PurchaseOrderLine;
import org.mapstruct.*;

/** MapStruct mapper for PO line. */
@Mapper(config = PlatformMapperConfig.class)
public interface PurchaseOrderLineMapper {

    @Mapping(target = "purchaseOrderId", source = "purchaseOrder.id")
    @Mapping(target = "itemId", source = "item.id")
    PurchaseOrderLineResponse toResponse(PurchaseOrderLine entity);
}
