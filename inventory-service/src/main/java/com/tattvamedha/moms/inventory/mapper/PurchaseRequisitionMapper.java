package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.PurchaseRequisitionResponse;

import com.tattvamedha.moms.inventory.entity.PurchaseRequisition;
import org.mapstruct.*;

/** MapStruct mapper for Purchase requisition. */
@Mapper(config = PlatformMapperConfig.class)
public interface PurchaseRequisitionMapper {

    @Mapping(target = "storeId", source = "store.id")
    PurchaseRequisitionResponse toResponse(PurchaseRequisition entity);
}
