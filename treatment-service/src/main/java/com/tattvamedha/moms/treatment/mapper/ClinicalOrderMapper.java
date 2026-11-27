package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.ClinicalOrderResponse;

import com.tattvamedha.moms.treatment.entity.ClinicalOrder;
import org.mapstruct.*;

/** MapStruct mapper for Clinical order. */
@Mapper(config = PlatformMapperConfig.class)
public interface ClinicalOrderMapper {

    @Mapping(target = "encounterId", source = "encounter.id")
    ClinicalOrderResponse toResponse(ClinicalOrder entity);
}
