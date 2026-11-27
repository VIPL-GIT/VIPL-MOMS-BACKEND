package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.NursingObservationResponse;

import com.tattvamedha.moms.admission.entity.NursingObservation;
import org.mapstruct.*;

/** MapStruct mapper for Nursing observation. */
@Mapper(config = PlatformMapperConfig.class)
public interface NursingObservationMapper {

    @Mapping(target = "admissionId", source = "admission.id")
    NursingObservationResponse toResponse(NursingObservation entity);
}
