package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.RefundResponse;

import com.tattvamedha.moms.billing.entity.Refund;
import org.mapstruct.*;

/** MapStruct mapper for Refund. */
@Mapper(config = PlatformMapperConfig.class)
public interface RefundMapper {

    @Mapping(target = "invoiceId", source = "invoice.id")
    @Mapping(target = "paymentId", source = "payment.id")
    @Mapping(target = "depositId", source = "deposit.id")
    RefundResponse toResponse(Refund entity);
}
