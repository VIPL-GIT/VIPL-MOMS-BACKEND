package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.DispensationLineResponse;

import com.tattvamedha.moms.pharmacy.entity.DispensationLine;
import org.mapstruct.*;

/** MapStruct mapper for Dispensation line. */
@Mapper(config = PlatformMapperConfig.class)
public interface DispensationLineMapper {

    @Mapping(target = "dispensationId", source = "dispensation.id")
    @Mapping(target = "prescriptionItemId", source = "prescriptionItem.id")
    @Mapping(target = "batchId", source = "batch.id")
    DispensationLineResponse toResponse(DispensationLine entity);
}
