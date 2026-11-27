package com.tattvamedha.moms.integration.mapper;

import com.tattvamedha.moms.integration.dto.request.ExternalSystemRequest;
import com.tattvamedha.moms.integration.dto.response.ExternalSystemResponse;
import com.tattvamedha.moms.integration.entity.ExternalSystem;
import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;
import com.tattvamedha.moms.integration.entity.enums.SystemType;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:39:45+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class ExternalSystemMapperImpl implements ExternalSystemMapper {

    @Override
    public ExternalSystemResponse toResponse(ExternalSystem entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        SystemType systemType = null;
        String baseUrl = null;
        String credentialSecretName = null;
        String notes = null;
        IntegrationStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        systemType = entity.getSystemType();
        baseUrl = entity.getBaseUrl();
        credentialSecretName = entity.getCredentialSecretName();
        notes = entity.getNotes();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ExternalSystemResponse externalSystemResponse = new ExternalSystemResponse( id, tenantId, hospitalId, code, name, systemType, baseUrl, credentialSecretName, notes, status, createdAt, updatedAt, version );

        return externalSystemResponse;
    }

    @Override
    public ExternalSystem toEntity(ExternalSystemRequest request) {
        if ( request == null ) {
            return null;
        }

        ExternalSystem externalSystem = new ExternalSystem();

        externalSystem.setCode( request.code() );
        externalSystem.setName( request.name() );
        externalSystem.setSystemType( request.systemType() );
        externalSystem.setBaseUrl( request.baseUrl() );
        externalSystem.setCredentialSecretName( request.credentialSecretName() );
        externalSystem.setNotes( request.notes() );

        return externalSystem;
    }

    @Override
    public void update(ExternalSystemRequest request, ExternalSystem entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setSystemType( request.systemType() );
        entity.setBaseUrl( request.baseUrl() );
        entity.setCredentialSecretName( request.credentialSecretName() );
        entity.setNotes( request.notes() );
    }
}
