package com.tattvamedha.moms.consumer.mapper;

import com.tattvamedha.moms.consumer.dto.response.PatientConsentResponse;
import com.tattvamedha.moms.consumer.dto.request.PatientConsentRequest;
import com.tattvamedha.moms.consumer.entity.PatientConsent;
import org.mapstruct.*;

/** MapStruct mapper for Patient consent. */
@Mapper(config = PlatformMapperConfig.class)
public interface PatientConsentMapper {

    @Mapping(target = "patientId", source = "patient.id")
    PatientConsentResponse toResponse(PatientConsent entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "consentType", source = "consentType")
    @Mapping(target = "grantedByName", source = "grantedByName")
    @Mapping(target = "grantedByRelationship", source = "grantedByRelationship")
    @Mapping(target = "purpose", source = "purpose")
    @Mapping(target = "validUntil", source = "validUntil")
    @Mapping(target = "documentReference", source = "documentReference")
    PatientConsent toEntity(PatientConsentRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "grantedByName", source = "grantedByName")
    @Mapping(target = "grantedByRelationship", source = "grantedByRelationship")
    @Mapping(target = "purpose", source = "purpose")
    @Mapping(target = "validUntil", source = "validUntil")
    @Mapping(target = "documentReference", source = "documentReference")
    void update(PatientConsentRequest request, @MappingTarget PatientConsent entity);
}
