package com.tattvamedha.moms.laboratory.mapper;

import com.tattvamedha.moms.laboratory.dto.response.LabOrderResponse;

import com.tattvamedha.moms.laboratory.entity.LabOrder;
import org.mapstruct.*;

/** MapStruct mapper for Lab order. */
@Mapper(config = PlatformMapperConfig.class)
public interface LabOrderMapper {

    @Mapping(target = "testDefinitionId", source = "testDefinition.id")
    @Mapping(target = "section", source = "testDefinition.section")
    LabOrderResponse toResponse(LabOrder entity);
}
