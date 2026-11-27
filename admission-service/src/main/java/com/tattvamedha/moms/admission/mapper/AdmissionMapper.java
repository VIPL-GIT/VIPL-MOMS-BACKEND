package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.AdmissionResponse;

import com.tattvamedha.moms.admission.entity.Admission;
import org.mapstruct.*;

/** MapStruct mapper for Admission. */
@Mapper(config = PlatformMapperConfig.class)
public interface AdmissionMapper {

    @Mapping(target = "wardId", source = "ward.id")
    @Mapping(target = "currentBedId", source = "currentBed.id")
    @Mapping(target = "wardName", source = "ward.name")
    @Mapping(target = "currentBedNumber", source = "currentBed.bedNumber")
    @Mapping(target = "currentRoomNumber", source = "currentBed.roomNumber")
    @Mapping(target = "currentBedType", source = "currentBed.bedType")
    @Mapping(target = "currentLocation", expression = "java(com.tattvamedha.moms.admission.dto.AdmissionDtos.location(entity.getCurrentBed()))")
    AdmissionResponse toResponse(Admission entity);
}
