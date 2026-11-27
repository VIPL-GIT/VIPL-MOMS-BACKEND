package com.tattvamedha.moms.radiology.mapper;

import com.tattvamedha.moms.radiology.dto.response.ImagingOrderResponse;

import com.tattvamedha.moms.radiology.entity.ImagingOrder;
import org.mapstruct.*;

/** MapStruct mapper for Imaging order. */
@Mapper(config = PlatformMapperConfig.class)
public interface ImagingOrderMapper {

    @Mapping(target = "examinationId", source = "examination.id")
    @Mapping(target = "modality", source = "examination.modality")
    ImagingOrderResponse toResponse(ImagingOrder entity);
}
