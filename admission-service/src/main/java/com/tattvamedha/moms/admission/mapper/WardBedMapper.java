package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.WardBedResponse;

import com.tattvamedha.moms.admission.entity.WardBed;
import org.mapstruct.*;

/** MapStruct mapper for Ward bed. */
@Mapper(config = PlatformMapperConfig.class)
public interface WardBedMapper {

    @Mapping(target = "wardId", source = "ward.id")
    WardBedResponse toResponse(WardBed entity);
}
