package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.DepositResponse;

import com.tattvamedha.moms.billing.entity.Deposit;
import org.mapstruct.*;

/** MapStruct mapper for Advance deposit. */
@Mapper(config = PlatformMapperConfig.class)
public interface DepositMapper {

    
    DepositResponse toResponse(Deposit entity);
}
