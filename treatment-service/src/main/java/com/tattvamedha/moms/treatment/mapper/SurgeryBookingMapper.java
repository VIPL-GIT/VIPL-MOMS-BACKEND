package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.SurgeryBookingResponse;

import com.tattvamedha.moms.treatment.entity.SurgeryBooking;
import org.mapstruct.*;

/** MapStruct mapper for Surgery booking. */
@Mapper(config = PlatformMapperConfig.class)
public interface SurgeryBookingMapper {

    
    SurgeryBookingResponse toResponse(SurgeryBooking entity);
}
