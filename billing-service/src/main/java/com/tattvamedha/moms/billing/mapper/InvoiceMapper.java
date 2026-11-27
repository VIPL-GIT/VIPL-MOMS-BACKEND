package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.InvoiceResponse;

import com.tattvamedha.moms.billing.entity.Invoice;
import org.mapstruct.*;

/** MapStruct mapper for Invoice. */
@Mapper(config = PlatformMapperConfig.class)
public interface InvoiceMapper {

    
    InvoiceResponse toResponse(Invoice entity);
}
