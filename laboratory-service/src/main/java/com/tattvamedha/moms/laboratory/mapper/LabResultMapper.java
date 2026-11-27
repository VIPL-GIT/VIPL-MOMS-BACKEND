package com.tattvamedha.moms.laboratory.mapper;

import com.tattvamedha.moms.laboratory.dto.response.LabResultResponse;

import com.tattvamedha.moms.laboratory.entity.LabResult;
import org.mapstruct.*;

/** MapStruct mapper for Lab result. */
@Mapper(config = PlatformMapperConfig.class)
public interface LabResultMapper {

    @Mapping(target = "labOrderId", source = "labOrder.id")
    @Mapping(target = "parameterId", source = "parameter.id")
    LabResultResponse toResponse(LabResult entity);
}
