package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.ChargeResponse;

import com.tattvamedha.moms.billing.entity.Charge;
import org.mapstruct.*;

/** MapStruct mapper for Charge. */
@Mapper(config = PlatformMapperConfig.class)
public interface ChargeMapper {

    
    ChargeResponse toResponse(Charge entity);
}
