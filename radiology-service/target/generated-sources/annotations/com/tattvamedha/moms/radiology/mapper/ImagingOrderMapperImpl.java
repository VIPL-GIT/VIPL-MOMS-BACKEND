package com.tattvamedha.moms.radiology.mapper;

import com.tattvamedha.moms.radiology.dto.response.ImagingOrderResponse;
import com.tattvamedha.moms.radiology.entity.ImagingExamination;
import com.tattvamedha.moms.radiology.entity.ImagingOrder;
import com.tattvamedha.moms.radiology.entity.enums.ImagingStatus;
import com.tattvamedha.moms.radiology.entity.enums.Modality;
import com.tattvamedha.moms.radiology.entity.enums.Priority;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:37:46+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class ImagingOrderMapperImpl implements ImagingOrderMapper {

    @Override
    public ImagingOrderResponse toResponse(ImagingOrder entity) {
        if ( entity == null ) {
            return null;
        }

        UUID examinationId = null;
        Modality modality = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID clinicalOrderId = null;
        String clinicalOrderNumber = null;
        UUID encounterId = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        UUID serviceId = null;
        String serviceName = null;
        Priority priority = null;
        ImagingStatus status = null;
        String clinicalNotes = null;
        String orderingDoctorName = null;
        Instant orderedAt = null;
        Instant scheduledAt = null;
        String roomName = null;
        Instant performedAt = null;
        UUID performedBy = null;
        String accessionNumber = null;
        String studyInstanceUid = null;
        String pacsUrl = null;
        String findings = null;
        String impression = null;
        Instant reportedAt = null;
        UUID reportedBy = null;
        Instant verifiedAt = null;
        UUID verifiedBy = null;
        String verifierName = null;
        String cancellationReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;
        String technicianNotes = null;
        String performerName = null;
        String reporterName = null;
        Instant amendedAt = null;
        Instant startedAt = null;
        String starterName = null;

        examinationId = entityExaminationId( entity );
        modality = entityExaminationModality( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        clinicalOrderId = entity.getClinicalOrderId();
        clinicalOrderNumber = entity.getClinicalOrderNumber();
        encounterId = entity.getEncounterId();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        serviceId = entity.getServiceId();
        serviceName = entity.getServiceName();
        priority = entity.getPriority();
        status = entity.getStatus();
        clinicalNotes = entity.getClinicalNotes();
        orderingDoctorName = entity.getOrderingDoctorName();
        orderedAt = entity.getOrderedAt();
        scheduledAt = entity.getScheduledAt();
        roomName = entity.getRoomName();
        performedAt = entity.getPerformedAt();
        performedBy = entity.getPerformedBy();
        accessionNumber = entity.getAccessionNumber();
        studyInstanceUid = entity.getStudyInstanceUid();
        pacsUrl = entity.getPacsUrl();
        findings = entity.getFindings();
        impression = entity.getImpression();
        reportedAt = entity.getReportedAt();
        reportedBy = entity.getReportedBy();
        verifiedAt = entity.getVerifiedAt();
        verifiedBy = entity.getVerifiedBy();
        verifierName = entity.getVerifierName();
        cancellationReason = entity.getCancellationReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();
        technicianNotes = entity.getTechnicianNotes();
        performerName = entity.getPerformerName();
        reporterName = entity.getReporterName();
        amendedAt = entity.getAmendedAt();
        startedAt = entity.getStartedAt();
        starterName = entity.getStarterName();

        ImagingOrderResponse imagingOrderResponse = new ImagingOrderResponse( id, tenantId, hospitalId, clinicalOrderId, clinicalOrderNumber, encounterId, patientId, patientName, patientUhid, serviceId, serviceName, examinationId, priority, status, clinicalNotes, orderingDoctorName, orderedAt, scheduledAt, roomName, performedAt, performedBy, accessionNumber, studyInstanceUid, pacsUrl, findings, impression, reportedAt, reportedBy, verifiedAt, verifiedBy, verifierName, cancellationReason, createdAt, updatedAt, version, technicianNotes, performerName, reporterName, amendedAt, startedAt, starterName, modality );

        return imagingOrderResponse;
    }

    private UUID entityExaminationId(ImagingOrder imagingOrder) {
        ImagingExamination examination = imagingOrder.getExamination();
        if ( examination == null ) {
            return null;
        }
        return examination.getId();
    }

    private Modality entityExaminationModality(ImagingOrder imagingOrder) {
        ImagingExamination examination = imagingOrder.getExamination();
        if ( examination == null ) {
            return null;
        }
        return examination.getModality();
    }
}
