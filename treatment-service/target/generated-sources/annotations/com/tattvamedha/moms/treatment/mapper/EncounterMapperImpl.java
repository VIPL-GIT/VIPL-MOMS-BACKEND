package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.EncounterResponse;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.enums.EncounterStatus;
import com.tattvamedha.moms.treatment.entity.enums.EncounterType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T11:07:49+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.9 (Oracle Corporation)"
)
@Component
public class EncounterMapperImpl implements EncounterMapper {

    @Override
    public EncounterResponse toResponse(Encounter entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String encounterNumber = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        String patientMrn = null;
        String patientGender = null;
        LocalDate patientDateOfBirth = null;
        EncounterType encounterType = null;
        EncounterStatus status = null;
        UUID appointmentId = null;
        UUID admissionId = null;
        UUID departmentId = null;
        String departmentName = null;
        UUID doctorId = null;
        String doctorName = null;
        Instant startedAt = null;
        Instant completedAt = null;
        String chiefComplaint = null;
        String historyOfPresentIllness = null;
        String examinationNotes = null;
        String clinicalNotes = null;
        LocalDate followUpDate = null;
        String followUpInstructions = null;
        String cancellationReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        encounterNumber = entity.getEncounterNumber();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        patientMrn = entity.getPatientMrn();
        patientGender = entity.getPatientGender();
        patientDateOfBirth = entity.getPatientDateOfBirth();
        encounterType = entity.getEncounterType();
        status = entity.getStatus();
        appointmentId = entity.getAppointmentId();
        admissionId = entity.getAdmissionId();
        departmentId = entity.getDepartmentId();
        departmentName = entity.getDepartmentName();
        doctorId = entity.getDoctorId();
        doctorName = entity.getDoctorName();
        startedAt = entity.getStartedAt();
        completedAt = entity.getCompletedAt();
        chiefComplaint = entity.getChiefComplaint();
        historyOfPresentIllness = entity.getHistoryOfPresentIllness();
        examinationNotes = entity.getExaminationNotes();
        clinicalNotes = entity.getClinicalNotes();
        followUpDate = entity.getFollowUpDate();
        followUpInstructions = entity.getFollowUpInstructions();
        cancellationReason = entity.getCancellationReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        EncounterResponse encounterResponse = new EncounterResponse( id, tenantId, hospitalId, encounterNumber, patientId, patientName, patientUhid, patientMrn, patientGender, patientDateOfBirth, encounterType, status, appointmentId, admissionId, departmentId, departmentName, doctorId, doctorName, startedAt, completedAt, chiefComplaint, historyOfPresentIllness, examinationNotes, clinicalNotes, followUpDate, followUpInstructions, cancellationReason, createdAt, updatedAt, version );

        return encounterResponse;
    }
}
