package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.WardResponse;
import com.tattvamedha.moms.admission.dto.request.WardRequest;
import com.tattvamedha.moms.admission.entity.Ward;
import org.mapstruct.*;

/** MapStruct mapper for Ward. */
@Mapper(config = PlatformMapperConfig.class)
public interface WardMapper {

    
    WardResponse toResponse(Ward entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "wardType", source = "wardType")
    @Mapping(target = "departmentId", source = "departmentId")
    @Mapping(target = "tariffClass", source = "tariffClass")
    @Mapping(target = "bedChargeServiceId", source = "bedChargeServiceId")
    @Mapping(target = "nursingStation", source = "nursingStation")
    Ward toEntity(WardRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "wardType", source = "wardType")
    @Mapping(target = "departmentId", source = "departmentId")
    @Mapping(target = "tariffClass", source = "tariffClass")
    @Mapping(target = "bedChargeServiceId", source = "bedChargeServiceId")
    @Mapping(target = "nursingStation", source = "nursingStation")
    void update(WardRequest request, @MappingTarget Ward entity);
}
