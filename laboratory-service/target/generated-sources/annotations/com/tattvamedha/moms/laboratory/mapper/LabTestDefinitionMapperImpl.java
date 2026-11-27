package com.tattvamedha.moms.laboratory.mapper;

import com.tattvamedha.moms.laboratory.dto.request.LabTestDefinitionRequest;
import com.tattvamedha.moms.laboratory.dto.response.LabTestDefinitionResponse;
import com.tattvamedha.moms.laboratory.entity.LabTestDefinition;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.entity.enums.SpecimenType;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:37:27+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class LabTestDefinitionMapperImpl implements LabTestDefinitionMapper {

    @Override
    public LabTestDefinitionResponse toResponse(LabTestDefinition entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        UUID serviceId = null;
        LabSection section = null;
        SpecimenType specimenType = null;
        String container = null;
        Integer turnaroundHours = null;
        String method = null;
        MasterStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        serviceId = entity.getServiceId();
        section = entity.getSection();
        specimenType = entity.getSpecimenType();
        container = entity.getContainer();
        turnaroundHours = entity.getTurnaroundHours();
        method = entity.getMethod();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        LabTestDefinitionResponse labTestDefinitionResponse = new LabTestDefinitionResponse( id, tenantId, hospitalId, code, name, serviceId, section, specimenType, container, turnaroundHours, method, status, createdAt, updatedAt, version );

        return labTestDefinitionResponse;
    }

    @Override
    public LabTestDefinition toEntity(LabTestDefinitionRequest request) {
        if ( request == null ) {
            return null;
        }

        LabTestDefinition labTestDefinition = new LabTestDefinition();

        labTestDefinition.setCode( request.code() );
        labTestDefinition.setName( request.name() );
        labTestDefinition.setServiceId( request.serviceId() );
        labTestDefinition.setSection( request.section() );
        labTestDefinition.setSpecimenType( request.specimenType() );
        labTestDefinition.setContainer( request.container() );
        labTestDefinition.setTurnaroundHours( request.turnaroundHours() );
        labTestDefinition.setMethod( request.method() );

        return labTestDefinition;
    }

    @Override
    public void update(LabTestDefinitionRequest request, LabTestDefinition entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setServiceId( request.serviceId() );
        entity.setSection( request.section() );
        entity.setSpecimenType( request.specimenType() );
        entity.setContainer( request.container() );
        entity.setTurnaroundHours( request.turnaroundHours() );
        entity.setMethod( request.method() );
    }
}
