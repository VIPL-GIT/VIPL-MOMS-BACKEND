package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.DoctorRoundResponse;

import com.tattvamedha.moms.admission.entity.DoctorRound;
import org.mapstruct.*;

/** MapStruct mapper for Doctor round. */
@Mapper(config = PlatformMapperConfig.class)
public interface DoctorRoundMapper {

    @Mapping(target = "admissionId", source = "admission.id")
    DoctorRoundResponse toResponse(DoctorRound entity);
}
