package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.PurchaseRequisitionLineResponse;

import com.tattvamedha.moms.inventory.entity.PurchaseRequisitionLine;
import org.mapstruct.*;

/** MapStruct mapper for Requisition line. */
@Mapper(config = PlatformMapperConfig.class)
public interface PurchaseRequisitionLineMapper {

    @Mapping(target = "requisitionId", source = "requisition.id")
    @Mapping(target = "itemId", source = "item.id")
    PurchaseRequisitionLineResponse toResponse(PurchaseRequisitionLine entity);
}
