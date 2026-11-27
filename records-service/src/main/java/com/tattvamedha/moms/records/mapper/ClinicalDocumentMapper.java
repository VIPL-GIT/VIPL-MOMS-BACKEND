package com.tattvamedha.moms.records.mapper;

import com.tattvamedha.moms.records.dto.response.ClinicalDocumentResponse;
import com.tattvamedha.moms.records.dto.request.ClinicalDocumentRequest;
import com.tattvamedha.moms.records.entity.ClinicalDocument;
import org.mapstruct.*;

/** MapStruct mapper for Clinical document. */
@Mapper(config = PlatformMapperConfig.class)
public interface ClinicalDocumentMapper {

    
    ClinicalDocumentResponse toResponse(ClinicalDocument entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "patientId", source = "patientId")
    @Mapping(target = "encounterId", source = "encounterId")
    @Mapping(target = "documentType", source = "documentType")
    @Mapping(target = "source", source = "source")
    @Mapping(target = "title", source = "title")
    @Mapping(target = "documentDate", source = "documentDate")
    @Mapping(target = "externalFacility", source = "externalFacility")
    @Mapping(target = "storageKey", source = "storageKey")
    @Mapping(target = "contentType", source = "contentType")
    @Mapping(target = "sizeBytes", source = "sizeBytes")
    @Mapping(target = "sha256", source = "sha256")
    @Mapping(target = "confidential", source = "confidential")
    ClinicalDocument toEntity(ClinicalDocumentRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "encounterId", source = "encounterId")
    @Mapping(target = "documentType", source = "documentType")
    @Mapping(target = "source", source = "source")
    @Mapping(target = "title", source = "title")
    @Mapping(target = "documentDate", source = "documentDate")
    @Mapping(target = "externalFacility", source = "externalFacility")
    @Mapping(target = "storageKey", source = "storageKey")
    @Mapping(target = "contentType", source = "contentType")
    @Mapping(target = "sizeBytes", source = "sizeBytes")
    @Mapping(target = "sha256", source = "sha256")
    @Mapping(target = "confidential", source = "confidential")
    void update(ClinicalDocumentRequest request, @MappingTarget ClinicalDocument entity);
}
