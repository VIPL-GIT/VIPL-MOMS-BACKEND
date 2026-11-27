package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.StockTransactionResponse;

import com.tattvamedha.moms.pharmacy.entity.StockTransaction;
import org.mapstruct.*;

/** MapStruct mapper for Stock transaction. */
@Mapper(config = PlatformMapperConfig.class)
public interface StockTransactionMapper {

    @Mapping(target = "batchId", source = "batch.id")
    StockTransactionResponse toResponse(StockTransaction entity);
}
