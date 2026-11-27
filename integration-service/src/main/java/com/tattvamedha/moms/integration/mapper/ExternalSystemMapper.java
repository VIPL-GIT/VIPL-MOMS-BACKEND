package com.tattvamedha.moms.integration.mapper;

import com.tattvamedha.moms.integration.dto.response.ExternalSystemResponse;
import com.tattvamedha.moms.integration.dto.request.ExternalSystemRequest;
import com.tattvamedha.moms.integration.entity.ExternalSystem;
import org.mapstruct.*;

/** MapStruct mapper for External system. */
@Mapper(config = PlatformMapperConfig.class)
public interface ExternalSystemMapper {

    
    ExternalSystemResponse toResponse(ExternalSystem entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "systemType", source = "systemType")
    @Mapping(target = "baseUrl", source = "baseUrl")
    @Mapping(target = "credentialSecretName", source = "credentialSecretName")
    @Mapping(target = "notes", source = "notes")
    ExternalSystem toEntity(ExternalSystemRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "systemType", source = "systemType")
    @Mapping(target = "baseUrl", source = "baseUrl")
    @Mapping(target = "credentialSecretName", source = "credentialSecretName")
    @Mapping(target = "notes", source = "notes")
    void update(ExternalSystemRequest request, @MappingTarget ExternalSystem entity);
}
