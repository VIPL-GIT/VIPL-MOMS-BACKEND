package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.StockBalanceResponse;

import com.tattvamedha.moms.inventory.entity.StockBalance;
import org.mapstruct.*;

/** MapStruct mapper for Stock balance. */
@Mapper(config = PlatformMapperConfig.class)
public interface StockBalanceMapper {

    @Mapping(target = "storeId", source = "store.id")
    @Mapping(target = "itemId", source = "item.id")
    StockBalanceResponse toResponse(StockBalance entity);
}
