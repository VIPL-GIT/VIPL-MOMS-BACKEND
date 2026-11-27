package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.ReferralResponse;
import com.tattvamedha.moms.treatment.dto.request.ReferralRequest;
import com.tattvamedha.moms.treatment.entity.Referral;
import org.mapstruct.*;

/** MapStruct mapper for Referral. */
@Mapper(config = PlatformMapperConfig.class)
public interface ReferralMapper {

    @Mapping(target = "encounterId", source = "encounter.id")
    ReferralResponse toResponse(Referral entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "referralType", source = "referralType")
    @Mapping(target = "toDepartmentId", source = "toDepartmentId")
    @Mapping(target = "toDoctorId", source = "toDoctorId")
    @Mapping(target = "externalFacility", source = "externalFacility")
    @Mapping(target = "reason", source = "reason")
    @Mapping(target = "priority", source = "priority")
    Referral toEntity(ReferralRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "referralType", source = "referralType")
    @Mapping(target = "toDepartmentId", source = "toDepartmentId")
    @Mapping(target = "toDoctorId", source = "toDoctorId")
    @Mapping(target = "externalFacility", source = "externalFacility")
    @Mapping(target = "reason", source = "reason")
    @Mapping(target = "priority", source = "priority")
    void update(ReferralRequest request, @MappingTarget Referral entity);
}
