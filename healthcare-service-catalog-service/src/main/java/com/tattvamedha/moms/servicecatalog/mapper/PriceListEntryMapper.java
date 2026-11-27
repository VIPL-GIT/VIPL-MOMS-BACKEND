package com.tattvamedha.moms.servicecatalog.mapper;

import com.tattvamedha.moms.servicecatalog.dto.response.PriceListEntryResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.PriceListEntryRequest;
import com.tattvamedha.moms.servicecatalog.entity.PriceListEntry;
import org.mapstruct.*;

/** MapStruct mapper for Tariff price. */
@Mapper(config = PlatformMapperConfig.class)
public interface PriceListEntryMapper {

    @Mapping(target = "serviceId", source = "service.id")
    PriceListEntryResponse toResponse(PriceListEntry entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "tariffClass", source = "tariffClass")
    @Mapping(target = "price", source = "price")
    @Mapping(target = "effectiveFrom", source = "effectiveFrom")
    @Mapping(target = "effectiveTo", source = "effectiveTo")
    PriceListEntry toEntity(PriceListEntryRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "tariffClass", source = "tariffClass")
    @Mapping(target = "price", source = "price")
    @Mapping(target = "effectiveFrom", source = "effectiveFrom")
    @Mapping(target = "effectiveTo", source = "effectiveTo")
    void update(PriceListEntryRequest request, @MappingTarget PriceListEntry entity);
}
