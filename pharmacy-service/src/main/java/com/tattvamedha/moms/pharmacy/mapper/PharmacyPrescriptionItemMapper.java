package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.PharmacyPrescriptionItemResponse;

import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescriptionItem;
import org.mapstruct.*;

/** MapStruct mapper for Prescription item. */
@Mapper(config = PlatformMapperConfig.class)
public interface PharmacyPrescriptionItemMapper {

    @Mapping(target = "prescriptionId", source = "prescription.id")
    PharmacyPrescriptionItemResponse toResponse(PharmacyPrescriptionItem entity);
}
