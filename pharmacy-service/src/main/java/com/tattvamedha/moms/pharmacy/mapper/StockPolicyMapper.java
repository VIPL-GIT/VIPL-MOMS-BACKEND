package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.StockPolicyResponse;
import com.tattvamedha.moms.pharmacy.dto.request.StockPolicyRequest;
import com.tattvamedha.moms.pharmacy.entity.StockPolicy;
import org.mapstruct.*;

/** MapStruct mapper for Reorder policy. */
@Mapper(config = PlatformMapperConfig.class)
public interface StockPolicyMapper {

    @Mapping(target = "storeId", source = "store.id")
    StockPolicyResponse toResponse(StockPolicy entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "medicineId", source = "medicineId")
    @Mapping(target = "medicineName", source = "medicineName")
    @Mapping(target = "reorderLevel", source = "reorderLevel")
    @Mapping(target = "maximumLevel", source = "maximumLevel")
    StockPolicy toEntity(StockPolicyRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "medicineName", source = "medicineName")
    @Mapping(target = "reorderLevel", source = "reorderLevel")
    @Mapping(target = "maximumLevel", source = "maximumLevel")
    void update(StockPolicyRequest request, @MappingTarget StockPolicy entity);
}
