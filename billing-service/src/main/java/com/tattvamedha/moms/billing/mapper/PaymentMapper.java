package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.PaymentResponse;

import com.tattvamedha.moms.billing.entity.Payment;
import org.mapstruct.*;

/** MapStruct mapper for Payment. */
@Mapper(config = PlatformMapperConfig.class)
public interface PaymentMapper {

    @Mapping(target = "invoiceId", source = "invoice.id")
    @Mapping(target = "depositId", source = "deposit.id")
    PaymentResponse toResponse(Payment entity);
}
