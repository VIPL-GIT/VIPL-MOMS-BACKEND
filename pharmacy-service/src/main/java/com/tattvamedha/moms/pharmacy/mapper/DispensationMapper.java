package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.DispensationResponse;

import com.tattvamedha.moms.pharmacy.entity.Dispensation;
import org.mapstruct.*;

/** MapStruct mapper for Dispensation. */
@Mapper(config = PlatformMapperConfig.class)
public interface DispensationMapper {

    @Mapping(target = "prescriptionId", source = "prescription.id")
    @Mapping(target = "storeId", source = "store.id")
    DispensationResponse toResponse(Dispensation entity);
}
