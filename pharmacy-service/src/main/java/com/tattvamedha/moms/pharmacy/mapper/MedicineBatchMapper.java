package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.MedicineBatchResponse;

import com.tattvamedha.moms.pharmacy.entity.MedicineBatch;
import org.mapstruct.*;

/** MapStruct mapper for Medicine batch. */
@Mapper(config = PlatformMapperConfig.class)
public interface MedicineBatchMapper {

    @Mapping(target = "storeId", source = "store.id")
    MedicineBatchResponse toResponse(MedicineBatch entity);
}
