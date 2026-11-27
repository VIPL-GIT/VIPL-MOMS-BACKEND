package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.EncounterResponse;

import com.tattvamedha.moms.treatment.entity.Encounter;
import org.mapstruct.*;

/** MapStruct mapper for Encounter. */
@Mapper(config = PlatformMapperConfig.class)
public interface EncounterMapper {

    
    EncounterResponse toResponse(Encounter entity);
}
