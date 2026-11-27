package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.PharmacyStoreResponse;
import com.tattvamedha.moms.pharmacy.dto.request.PharmacyStoreRequest;
import com.tattvamedha.moms.pharmacy.entity.PharmacyStore;
import org.mapstruct.*;

/** MapStruct mapper for Pharmacy store. */
@Mapper(config = PlatformMapperConfig.class)
public interface PharmacyStoreMapper {

    
    PharmacyStoreResponse toResponse(PharmacyStore entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "storeType", source = "storeType")
    @Mapping(target = "location", source = "location")
    @Mapping(target = "drugLicenseNumber", source = "drugLicenseNumber")
    PharmacyStore toEntity(PharmacyStoreRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "storeType", source = "storeType")
    @Mapping(target = "location", source = "location")
    @Mapping(target = "drugLicenseNumber", source = "drugLicenseNumber")
    void update(PharmacyStoreRequest request, @MappingTarget PharmacyStore entity);
}
