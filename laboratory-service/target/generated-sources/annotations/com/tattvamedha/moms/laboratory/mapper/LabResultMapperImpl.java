package com.tattvamedha.moms.laboratory.mapper;

import com.tattvamedha.moms.laboratory.dto.response.LabResultResponse;
import com.tattvamedha.moms.laboratory.entity.LabOrder;
import com.tattvamedha.moms.laboratory.entity.LabResult;
import com.tattvamedha.moms.laboratory.entity.LabTestParameter;
import com.tattvamedha.moms.laboratory.entity.enums.ResultFlag;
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
public class LabResultMapperImpl implements LabResultMapper {

    @Override
    public LabResultResponse toResponse(LabResult entity) {
        if ( entity == null ) {
            return null;
        }

        UUID labOrderId = null;
        UUID parameterId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String parameterName = null;
        String unit = null;
        BigDecimal numericValue = null;
        String textValue = null;
        String referenceRange = null;
        ResultFlag flag = null;
        String comment = null;
        Integer sortOrder = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        labOrderId = entityLabOrderId( entity );
        parameterId = entityParameterId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        parameterName = entity.getParameterName();
        unit = entity.getUnit();
        numericValue = entity.getNumericValue();
        textValue = entity.getTextValue();
        referenceRange = entity.getReferenceRange();
        flag = entity.getFlag();
        comment = entity.getComment();
        sortOrder = entity.getSortOrder();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        LabResultResponse labResultResponse = new LabResultResponse( id, tenantId, hospitalId, labOrderId, parameterId, parameterName, unit, numericValue, textValue, referenceRange, flag, comment, sortOrder, createdAt, updatedAt, version );

        return labResultResponse;
    }

    private UUID entityLabOrderId(LabResult labResult) {
        LabOrder labOrder = labResult.getLabOrder();
        if ( labOrder == null ) {
            return null;
        }
        return labOrder.getId();
    }

    private UUID entityParameterId(LabResult labResult) {
        LabTestParameter parameter = labResult.getParameter();
        if ( parameter == null ) {
            return null;
        }
        return parameter.getId();
    }
}
