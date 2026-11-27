package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.PrescriptionItemResponse;

import com.tattvamedha.moms.treatment.entity.PrescriptionItem;
import org.mapstruct.*;

/** MapStruct mapper for Prescription item. */
@Mapper(config = PlatformMapperConfig.class)
public interface PrescriptionItemMapper {

    @Mapping(target = "prescriptionId", source = "prescription.id")
    PrescriptionItemResponse toResponse(PrescriptionItem entity);
}
