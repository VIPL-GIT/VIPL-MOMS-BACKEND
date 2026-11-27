package com.tattvamedha.moms.consumer.mapper;

import com.tattvamedha.moms.consumer.dto.response.PatientRegistrationResponse;

import com.tattvamedha.moms.consumer.entity.PatientRegistration;
import org.mapstruct.*;

/** MapStruct mapper for Patient registration. */
@Mapper(config = PlatformMapperConfig.class)
public interface PatientRegistrationMapper {

    @Mapping(target = "patientId", source = "patient.id")
    PatientRegistrationResponse toResponse(PatientRegistration entity);
}
