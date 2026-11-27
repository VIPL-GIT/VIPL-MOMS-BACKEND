package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.BedOccupancyResponse;

import com.tattvamedha.moms.admission.entity.BedOccupancy;
import org.mapstruct.*;

/** MapStruct mapper for Bed occupancy. */
@Mapper(config = PlatformMapperConfig.class)
public interface BedOccupancyMapper {

    @Mapping(target = "admissionId", source = "admission.id")
    @Mapping(target = "wardBedId", source = "wardBed.id")
    @Mapping(target = "bedNumber", source = "wardBed.bedNumber")
    @Mapping(target = "roomNumber", source = "wardBed.roomNumber")
    @Mapping(target = "wardName", source = "wardBed.ward.name")
    @Mapping(target = "location", expression = "java(com.tattvamedha.moms.admission.dto.AdmissionDtos.location(entity.getWardBed()))")
    @Mapping(target = "fromBedNumber", source = "fromWardBed.bedNumber")
    @Mapping(target = "fromWardName", source = "fromWardBed.ward.name")
    @Mapping(target = "fromLocation", expression = "java(com.tattvamedha.moms.admission.dto.AdmissionDtos.location(entity.getFromWardBed()))")
    BedOccupancyResponse toResponse(BedOccupancy entity);
}
