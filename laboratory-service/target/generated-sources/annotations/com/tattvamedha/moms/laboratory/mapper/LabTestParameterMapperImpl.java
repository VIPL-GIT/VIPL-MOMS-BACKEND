package com.tattvamedha.moms.laboratory.mapper;

import com.tattvamedha.moms.laboratory.dto.request.LabTestParameterRequest;
import com.tattvamedha.moms.laboratory.dto.response.LabTestParameterResponse;
import com.tattvamedha.moms.laboratory.entity.LabTestDefinition;
import com.tattvamedha.moms.laboratory.entity.LabTestParameter;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import com.tattvamedha.moms.laboratory.entity.enums.ResultType;
import java.math.BigDecimal;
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
public class LabTestParameterMapperImpl implements LabTestParameterMapper {

    @Override
    public LabTestParameterResponse toResponse(LabTestParameter entity) {
        if ( entity == null ) {
            return null;
        }

        UUID testDefinitionId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String code = null;
        String name = null;
        String unit = null;
        ResultType resultType = null;
        BigDecimal referenceLow = null;
        BigDecimal referenceHigh = null;
        BigDecimal criticalLow = null;
        BigDecimal criticalHigh = null;
        String referenceText = null;
        Integer sortOrder = null;
        MasterStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        testDefinitionId = entityTestDefinitionId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        code = entity.getCode();
        name = entity.getName();
        unit = entity.getUnit();
        resultType = entity.getResultType();
        referenceLow = entity.getReferenceLow();
        referenceHigh = entity.getReferenceHigh();
        criticalLow = entity.getCriticalLow();
        criticalHigh = entity.getCriticalHigh();
        referenceText = entity.getReferenceText();
        sortOrder = entity.getSortOrder();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        LabTestParameterResponse labTestParameterResponse = new LabTestParameterResponse( id, tenantId, hospitalId, testDefinitionId, code, name, unit, resultType, referenceLow, referenceHigh, criticalLow, criticalHigh, referenceText, sortOrder, status, createdAt, updatedAt, version );

        return labTestParameterResponse;
    }

    @Override
    public LabTestParameter toEntity(LabTestParameterRequest request) {
        if ( request == null ) {
            return null;
        }

        LabTestParameter labTestParameter = new LabTestParameter();

        labTestParameter.setCode( request.code() );
        labTestParameter.setName( request.name() );
        labTestParameter.setUnit( request.unit() );
        labTestParameter.setResultType( request.resultType() );
        labTestParameter.setReferenceLow( request.referenceLow() );
        labTestParameter.setReferenceHigh( request.referenceHigh() );
        labTestParameter.setCriticalLow( request.criticalLow() );
        labTestParameter.setCriticalHigh( request.criticalHigh() );
        labTestParameter.setReferenceText( request.referenceText() );
        labTestParameter.setSortOrder( request.sortOrder() );

        return labTestParameter;
    }

    @Override
    public void update(LabTestParameterRequest request, LabTestParameter entity) {
        if ( request == null ) {
            return;
        }

        entity.setCode( request.code() );
        entity.setName( request.name() );
        entity.setUnit( request.unit() );
        entity.setResultType( request.resultType() );
        entity.setReferenceLow( request.referenceLow() );
        entity.setReferenceHigh( request.referenceHigh() );
        entity.setCriticalLow( request.criticalLow() );
        entity.setCriticalHigh( request.criticalHigh() );
        entity.setReferenceText( request.referenceText() );
        entity.setSortOrder( request.sortOrder() );
    }

    private UUID entityTestDefinitionId(LabTestParameter labTestParameter) {
        LabTestDefinition testDefinition = labTestParameter.getTestDefinition();
        if ( testDefinition == null ) {
            return null;
        }
        return testDefinition.getId();
    }
}
