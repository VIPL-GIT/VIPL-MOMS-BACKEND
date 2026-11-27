package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.EmergencyVisitResponse;

import com.tattvamedha.moms.admission.entity.EmergencyVisit;
import org.mapstruct.*;

/** MapStruct mapper for Emergency visit. */
@Mapper(config = PlatformMapperConfig.class)
public interface EmergencyVisitMapper {

    
    EmergencyVisitResponse toResponse(EmergencyVisit entity);
}
