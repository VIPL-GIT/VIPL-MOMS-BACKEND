package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.ClinicalOrderResponse;
import com.tattvamedha.moms.treatment.entity.ClinicalOrder;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.OrderStatus;
import com.tattvamedha.moms.treatment.entity.enums.OrderType;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T11:07:49+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.9 (Oracle Corporation)"
)
@Component
public class ClinicalOrderMapperImpl implements ClinicalOrderMapper {

    @Override
    public ClinicalOrderResponse toResponse(ClinicalOrder entity) {
        if ( entity == null ) {
            return null;
        }

        UUID encounterId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String orderNumber = null;
        UUID patientId = null;
        OrderType orderType = null;
        UUID serviceId = null;
        String serviceCode = null;
        String serviceName = null;
        OrderPriority priority = null;
        OrderStatus status = null;
        String clinicalNotes = null;
        UUID orderedBy = null;
        Instant orderedAt = null;
        Instant completedAt = null;
        String resultSummary = null;
        String cancellationReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        encounterId = entityEncounterId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        orderNumber = entity.getOrderNumber();
        patientId = entity.getPatientId();
        orderType = entity.getOrderType();
        serviceId = entity.getServiceId();
        serviceCode = entity.getServiceCode();
        serviceName = entity.getServiceName();
        priority = entity.getPriority();
        status = entity.getStatus();
        clinicalNotes = entity.getClinicalNotes();
        orderedBy = entity.getOrderedBy();
        orderedAt = entity.getOrderedAt();
        completedAt = entity.getCompletedAt();
        resultSummary = entity.getResultSummary();
        cancellationReason = entity.getCancellationReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ClinicalOrderResponse clinicalOrderResponse = new ClinicalOrderResponse( id, tenantId, hospitalId, orderNumber, encounterId, patientId, orderType, serviceId, serviceCode, serviceName, priority, status, clinicalNotes, orderedBy, orderedAt, completedAt, resultSummary, cancellationReason, createdAt, updatedAt, version );

        return clinicalOrderResponse;
    }

    private UUID entityEncounterId(ClinicalOrder clinicalOrder) {
        Encounter encounter = clinicalOrder.getEncounter();
        if ( encounter == null ) {
            return null;
        }
        return encounter.getId();
    }
}
