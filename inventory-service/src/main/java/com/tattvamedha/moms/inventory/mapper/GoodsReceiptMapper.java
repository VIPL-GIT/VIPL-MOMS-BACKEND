package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.GoodsReceiptResponse;

import com.tattvamedha.moms.inventory.entity.GoodsReceipt;
import org.mapstruct.*;

/** MapStruct mapper for Goods receipt. */
@Mapper(config = PlatformMapperConfig.class)
public interface GoodsReceiptMapper {

    @Mapping(target = "purchaseOrderId", source = "purchaseOrder.id")
    GoodsReceiptResponse toResponse(GoodsReceipt entity);
}
