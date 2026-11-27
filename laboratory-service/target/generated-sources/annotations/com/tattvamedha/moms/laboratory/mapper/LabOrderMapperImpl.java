package com.tattvamedha.moms.laboratory.mapper;

import com.tattvamedha.moms.laboratory.dto.response.LabOrderResponse;
import com.tattvamedha.moms.laboratory.entity.LabOrder;
import com.tattvamedha.moms.laboratory.entity.LabTestDefinition;
import com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.Priority;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:37:24+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class LabOrderMapperImpl implements LabOrderMapper {

    @Override
    public LabOrderResponse toResponse(LabOrder entity) {
        if ( entity == null ) {
            return null;
        }

        UUID testDefinitionId = null;
        LabSection section = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID clinicalOrderId = null;
        String clinicalOrderNumber = null;
        UUID encounterId = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        String patientGender = null;
        LocalDate patientDateOfBirth = null;
        UUID serviceId = null;
        String serviceCode = null;
        String serviceName = null;
        Priority priority = null;
        LabOrderStatus status = null;
        String clinicalNotes = null;
        UUID orderingDoctorId = null;
        String orderingDoctorName = null;
        Instant orderedAt = null;
        String specimenNumber = null;
        Instant collectedAt = null;
        UUID collectedBy = null;
        Instant receivedAt = null;
        Instant resultEnteredAt = null;
        UUID resultEnteredBy = null;
        Instant verifiedAt = null;
        UUID verifiedBy = null;
        String verifierName = null;
        Integer rejectionCount = null;
        String lastRejectionReason = null;
        String cancellationReason = null;
        boolean criticalResult = false;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        testDefinitionId = entityTestDefinitionId( entity );
        section = entityTestDefinitionSection( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        clinicalOrderId = entity.getClinicalOrderId();
        clinicalOrderNumber = entity.getClinicalOrderNumber();
        encounterId = entity.getEncounterId();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        patientGender = entity.getPatientGender();
        patientDateOfBirth = entity.getPatientDateOfBirth();
        serviceId = entity.getServiceId();
        serviceCode = entity.getServiceCode();
        serviceName = entity.getServiceName();
        priority = entity.getPriority();
        status = entity.getStatus();
        clinicalNotes = entity.getClinicalNotes();
        orderingDoctorId = entity.getOrderingDoctorId();
        orderingDoctorName = entity.getOrderingDoctorName();
        orderedAt = entity.getOrderedAt();
        specimenNumber = entity.getSpecimenNumber();
        collectedAt = entity.getCollectedAt();
        collectedBy = entity.getCollectedBy();
        receivedAt = entity.getReceivedAt();
        resultEnteredAt = entity.getResultEnteredAt();
        resultEnteredBy = entity.getResultEnteredBy();
        verifiedAt = entity.getVerifiedAt();
        verifiedBy = entity.getVerifiedBy();
        verifierName = entity.getVerifierName();
        rejectionCount = entity.getRejectionCount();
        lastRejectionReason = entity.getLastRejectionReason();
        cancellationReason = entity.getCancellationReason();
        criticalResult = entity.isCriticalResult();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        LabOrderResponse labOrderResponse = new LabOrderResponse( id, tenantId, hospitalId, clinicalOrderId, clinicalOrderNumber, encounterId, patientId, patientName, patientUhid, patientGender, patientDateOfBirth, serviceId, serviceCode, serviceName, testDefinitionId, priority, status, clinicalNotes, orderingDoctorId, orderingDoctorName, orderedAt, specimenNumber, collectedAt, collectedBy, receivedAt, resultEnteredAt, resultEnteredBy, verifiedAt, verifiedBy, verifierName, rejectionCount, lastRejectionReason, cancellationReason, criticalResult, createdAt, updatedAt, version, section );

        return labOrderResponse;
    }

    private UUID entityTestDefinitionId(LabOrder labOrder) {
        LabTestDefinition testDefinition = labOrder.getTestDefinition();
        if ( testDefinition == null ) {
            return null;
        }
        return testDefinition.getId();
    }

    private LabSection entityTestDefinitionSection(LabOrder labOrder) {
        LabTestDefinition testDefinition = labOrder.getTestDefinition();
        if ( testDefinition == null ) {
            return null;
        }
        return testDefinition.getSection();
    }
}
