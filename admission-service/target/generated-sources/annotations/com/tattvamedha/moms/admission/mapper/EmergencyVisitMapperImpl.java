package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.EmergencyVisitResponse;
import com.tattvamedha.moms.admission.entity.EmergencyVisit;
import com.tattvamedha.moms.admission.entity.enums.ArrivalMode;
import com.tattvamedha.moms.admission.entity.enums.EmergencyStatus;
import com.tattvamedha.moms.admission.entity.enums.TriageLevel;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T11:03:13+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.9 (Oracle Corporation)"
)
@Component
public class EmergencyVisitMapperImpl implements EmergencyVisitMapper {

    @Override
    public EmergencyVisitResponse toResponse(EmergencyVisit entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String erNumber = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        Instant arrivalAt = null;
        ArrivalMode arrivalMode = null;
        String chiefComplaint = null;
        TriageLevel triageLevel = null;
        String triageNotes = null;
        Instant triagedAt = null;
        UUID triagedBy = null;
        UUID assignedDoctorId = null;
        String assignedDoctorName = null;
        String bayNumber = null;
        EmergencyStatus status = null;
        boolean medicoLegalCase = false;
        String mlcNumber = null;
        String policeStation = null;
        UUID encounterId = null;
        UUID admissionId = null;
        Instant dispositionAt = null;
        String dispositionNotes = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        erNumber = entity.getErNumber();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        arrivalAt = entity.getArrivalAt();
        arrivalMode = entity.getArrivalMode();
        chiefComplaint = entity.getChiefComplaint();
        triageLevel = entity.getTriageLevel();
        triageNotes = entity.getTriageNotes();
        triagedAt = entity.getTriagedAt();
        triagedBy = entity.getTriagedBy();
        assignedDoctorId = entity.getAssignedDoctorId();
        assignedDoctorName = entity.getAssignedDoctorName();
        bayNumber = entity.getBayNumber();
        status = entity.getStatus();
        medicoLegalCase = entity.isMedicoLegalCase();
        mlcNumber = entity.getMlcNumber();
        policeStation = entity.getPoliceStation();
        encounterId = entity.getEncounterId();
        admissionId = entity.getAdmissionId();
        dispositionAt = entity.getDispositionAt();
        dispositionNotes = entity.getDispositionNotes();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        EmergencyVisitResponse emergencyVisitResponse = new EmergencyVisitResponse( id, tenantId, hospitalId, erNumber, patientId, patientName, patientUhid, arrivalAt, arrivalMode, chiefComplaint, triageLevel, triageNotes, triagedAt, triagedBy, assignedDoctorId, assignedDoctorName, bayNumber, status, medicoLegalCase, mlcNumber, policeStation, encounterId, admissionId, dispositionAt, dispositionNotes, createdAt, updatedAt, version );

        return emergencyVisitResponse;
    }
}
