package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.InsuranceClaimResponse;

import com.tattvamedha.moms.billing.entity.InsuranceClaim;
import org.mapstruct.*;

/** MapStruct mapper for Insurance claim. */
@Mapper(config = PlatformMapperConfig.class)
public interface InsuranceClaimMapper {

    @Mapping(target = "invoiceId", source = "invoice.id")
    InsuranceClaimResponse toResponse(InsuranceClaim entity);
}
