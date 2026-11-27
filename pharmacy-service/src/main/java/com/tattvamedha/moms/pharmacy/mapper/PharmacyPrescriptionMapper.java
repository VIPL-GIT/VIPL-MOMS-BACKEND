package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.PharmacyPrescriptionResponse;

import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescription;
import org.mapstruct.*;

/** MapStruct mapper for Prescription. */
@Mapper(config = PlatformMapperConfig.class)
public interface PharmacyPrescriptionMapper {

    
    PharmacyPrescriptionResponse toResponse(PharmacyPrescription entity);
}
