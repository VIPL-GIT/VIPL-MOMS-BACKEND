package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.SurgeryBookingResponse;
import com.tattvamedha.moms.treatment.entity.SurgeryBooking;
import com.tattvamedha.moms.treatment.entity.enums.AnaesthesiaType;
import com.tattvamedha.moms.treatment.entity.enums.SurgeryStatus;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T11:07:50+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.9 (Oracle Corporation)"
)
@Component
public class SurgeryBookingMapperImpl implements SurgeryBookingMapper {

    @Override
    public SurgeryBookingResponse toResponse(SurgeryBooking entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String surgeryNumber = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        UUID encounterId = null;
        UUID admissionId = null;
        UUID procedureServiceId = null;
        String procedureName = null;
        UUID surgeonId = null;
        String surgeonName = null;
        UUID anaesthetistId = null;
        AnaesthesiaType anaesthesiaType = null;
        String theatreName = null;
        Instant scheduledStart = null;
        Instant scheduledEnd = null;
        SurgeryStatus status = null;
        boolean consentVerified = false;
        boolean siteMarked = false;
        boolean preOpChecklistComplete = false;
        Instant actualStart = null;
        Instant actualEnd = null;
        String operativeNotes = null;
        String postOpInstructions = null;
        String cancellationReason = null;
        boolean chargePosted = false;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        surgeryNumber = entity.getSurgeryNumber();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        encounterId = entity.getEncounterId();
        admissionId = entity.getAdmissionId();
        procedureServiceId = entity.getProcedureServiceId();
        procedureName = entity.getProcedureName();
        surgeonId = entity.getSurgeonId();
        surgeonName = entity.getSurgeonName();
        anaesthetistId = entity.getAnaesthetistId();
        anaesthesiaType = entity.getAnaesthesiaType();
        theatreName = entity.getTheatreName();
        scheduledStart = entity.getScheduledStart();
        scheduledEnd = entity.getScheduledEnd();
        status = entity.getStatus();
        consentVerified = entity.isConsentVerified();
        siteMarked = entity.isSiteMarked();
        preOpChecklistComplete = entity.isPreOpChecklistComplete();
        actualStart = entity.getActualStart();
        actualEnd = entity.getActualEnd();
        operativeNotes = entity.getOperativeNotes();
        postOpInstructions = entity.getPostOpInstructions();
        cancellationReason = entity.getCancellationReason();
        chargePosted = entity.isChargePosted();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        SurgeryBookingResponse surgeryBookingResponse = new SurgeryBookingResponse( id, tenantId, hospitalId, surgeryNumber, patientId, patientName, patientUhid, encounterId, admissionId, procedureServiceId, procedureName, surgeonId, surgeonName, anaesthetistId, anaesthesiaType, theatreName, scheduledStart, scheduledEnd, status, consentVerified, siteMarked, preOpChecklistComplete, actualStart, actualEnd, operativeNotes, postOpInstructions, cancellationReason, chargePosted, createdAt, updatedAt, version );

        return surgeryBookingResponse;
    }
}
