package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.StockMovementResponse;

import com.tattvamedha.moms.inventory.entity.StockMovement;
import org.mapstruct.*;

/** MapStruct mapper for Stock movement. */
@Mapper(config = PlatformMapperConfig.class)
public interface StockMovementMapper {

    @Mapping(target = "balanceId", source = "balance.id")
    StockMovementResponse toResponse(StockMovement entity);
}
