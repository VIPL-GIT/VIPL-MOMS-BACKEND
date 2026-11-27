package com.tattvamedha.moms.inventory.mapper;

import com.tattvamedha.moms.inventory.dto.response.SupplierResponse;
import com.tattvamedha.moms.inventory.dto.request.SupplierRequest;
import com.tattvamedha.moms.inventory.entity.Supplier;
import org.mapstruct.*;

/** MapStruct mapper for Supplier. */
@Mapper(config = PlatformMapperConfig.class)
public interface SupplierMapper {

    
    SupplierResponse toResponse(Supplier entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "gstin", source = "gstin")
    @Mapping(target = "drugLicenseNumber", source = "drugLicenseNumber")
    @Mapping(target = "contactPerson", source = "contactPerson")
    @Mapping(target = "mobile", source = "mobile")
    @Mapping(target = "email", source = "email")
    @Mapping(target = "address", source = "address")
    @Mapping(target = "paymentTermsDays", source = "paymentTermsDays")
    Supplier toEntity(SupplierRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "gstin", source = "gstin")
    @Mapping(target = "drugLicenseNumber", source = "drugLicenseNumber")
    @Mapping(target = "contactPerson", source = "contactPerson")
    @Mapping(target = "mobile", source = "mobile")
    @Mapping(target = "email", source = "email")
    @Mapping(target = "address", source = "address")
    @Mapping(target = "paymentTermsDays", source = "paymentTermsDays")
    void update(SupplierRequest request, @MappingTarget Supplier entity);
}
