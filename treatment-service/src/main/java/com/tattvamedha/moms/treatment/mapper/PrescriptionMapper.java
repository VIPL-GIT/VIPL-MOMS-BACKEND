package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.PrescriptionResponse;

import com.tattvamedha.moms.treatment.entity.Prescription;
import org.mapstruct.*;

/** MapStruct mapper for Prescription. */
@Mapper(config = PlatformMapperConfig.class)
public interface PrescriptionMapper {

    @Mapping(target = "encounterId", source = "encounter.id")
    PrescriptionResponse toResponse(Prescription entity);
}
