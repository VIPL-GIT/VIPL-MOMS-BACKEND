package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.VitalSignResponse;

import com.tattvamedha.moms.treatment.entity.VitalSign;
import org.mapstruct.*;

/** MapStruct mapper for Vital signs. */
@Mapper(config = PlatformMapperConfig.class)
public interface VitalSignMapper {

    @Mapping(target = "encounterId", source = "encounter.id")
    VitalSignResponse toResponse(VitalSign entity);
}
