package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.DiagnosisResponse;

import com.tattvamedha.moms.treatment.entity.Diagnosis;
import org.mapstruct.*;

/** MapStruct mapper for Diagnosis. */
@Mapper(config = PlatformMapperConfig.class)
public interface DiagnosisMapper {

    @Mapping(target = "encounterId", source = "encounter.id")
    DiagnosisResponse toResponse(Diagnosis entity);
}
