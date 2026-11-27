package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.InvoiceLineResponse;

import com.tattvamedha.moms.billing.entity.InvoiceLine;
import org.mapstruct.*;

/** MapStruct mapper for Invoice line. */
@Mapper(config = PlatformMapperConfig.class)
public interface InvoiceLineMapper {

    @Mapping(target = "invoiceId", source = "invoice.id")
    @Mapping(target = "chargeId", source = "charge.id")
    InvoiceLineResponse toResponse(InvoiceLine entity);
}
