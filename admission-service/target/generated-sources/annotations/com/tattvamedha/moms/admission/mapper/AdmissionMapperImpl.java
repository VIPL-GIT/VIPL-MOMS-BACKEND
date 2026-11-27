package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.AdmissionResponse;
import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.Ward;
import com.tattvamedha.moms.admission.entity.WardBed;
import com.tattvamedha.moms.admission.entity.enums.AdmissionSource;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.entity.enums.AdmissionType;
import com.tattvamedha.moms.admission.entity.enums.DischargeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T11:03:13+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.9 (Oracle Corporation)"
)
@Component
public class AdmissionMapperImpl implements AdmissionMapper {

    @Override
    public AdmissionResponse toResponse(Admission entity) {
        if ( entity == null ) {
            return null;
        }

        UUID wardId = null;
        UUID currentBedId = null;
        String wardName = null;
        String currentBedNumber = null;
        String currentRoomNumber = null;
        String currentBedType = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String admissionNumber = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        String patientMrn = null;
        AdmissionType admissionType = null;
        AdmissionSource admissionSource = null;
        UUID encounterId = null;
        UUID emergencyVisitId = null;
        UUID admittingDoctorId = null;
        String admittingDoctorName = null;
        UUID attendingDoctorId = null;
        String attendingDoctorName = null;
        UUID departmentId = null;
        Instant admittedAt = null;
        LocalDate expectedDischargeDate = null;
        String provisionalDiagnosis = null;
        AdmissionStatus status = null;
        DischargeType dischargeType = null;
        Instant dischargeInitiatedAt = null;
        Instant dischargedAt = null;
        String finalDiagnosis = null;
        String dischargeSummary = null;
        String followUpInstructions = null;
        LocalDate followUpDate = null;
        boolean nursingClearance = false;
        boolean pharmacyClearance = false;
        boolean billingClearance = false;
        LocalDate lastBedChargeDate = null;
        String cancellationReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        wardId = entityWardId( entity );
        currentBedId = entityCurrentBedId( entity );
        wardName = entityWardName( entity );
        currentBedNumber = entityCurrentBedBedNumber( entity );
        currentRoomNumber = entityCurrentBedRoomNumber( entity );
        currentBedType = entityCurrentBedBedType( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        admissionNumber = entity.getAdmissionNumber();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        patientMrn = entity.getPatientMrn();
        admissionType = entity.getAdmissionType();
        admissionSource = entity.getAdmissionSource();
        encounterId = entity.getEncounterId();
        emergencyVisitId = entity.getEmergencyVisitId();
        admittingDoctorId = entity.getAdmittingDoctorId();
        admittingDoctorName = entity.getAdmittingDoctorName();
        attendingDoctorId = entity.getAttendingDoctorId();
        attendingDoctorName = entity.getAttendingDoctorName();
        departmentId = entity.getDepartmentId();
        admittedAt = entity.getAdmittedAt();
        expectedDischargeDate = entity.getExpectedDischargeDate();
        provisionalDiagnosis = entity.getProvisionalDiagnosis();
        status = entity.getStatus();
        dischargeType = entity.getDischargeType();
        dischargeInitiatedAt = entity.getDischargeInitiatedAt();
        dischargedAt = entity.getDischargedAt();
        finalDiagnosis = entity.getFinalDiagnosis();
        dischargeSummary = entity.getDischargeSummary();
        followUpInstructions = entity.getFollowUpInstructions();
        followUpDate = entity.getFollowUpDate();
        nursingClearance = entity.isNursingClearance();
        pharmacyClearance = entity.isPharmacyClearance();
        billingClearance = entity.isBillingClearance();
        lastBedChargeDate = entity.getLastBedChargeDate();
        cancellationReason = entity.getCancellationReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        String currentLocation = com.tattvamedha.moms.admission.dto.AdmissionDtos.location(entity.getCurrentBed());

        AdmissionResponse admissionResponse = new AdmissionResponse( id, tenantId, hospitalId, admissionNumber, patientId, patientName, patientUhid, patientMrn, admissionType, admissionSource, encounterId, emergencyVisitId, admittingDoctorId, admittingDoctorName, attendingDoctorId, attendingDoctorName, departmentId, wardId, currentBedId, admittedAt, expectedDischargeDate, provisionalDiagnosis, status, dischargeType, dischargeInitiatedAt, dischargedAt, finalDiagnosis, dischargeSummary, followUpInstructions, followUpDate, nursingClearance, pharmacyClearance, billingClearance, lastBedChargeDate, cancellationReason, createdAt, updatedAt, version, wardName, currentBedNumber, currentRoomNumber, currentBedType, currentLocation );

        return admissionResponse;
    }

    private UUID entityWardId(Admission admission) {
        Ward ward = admission.getWard();
        if ( ward == null ) {
            return null;
        }
        return ward.getId();
    }

    private UUID entityCurrentBedId(Admission admission) {
        WardBed currentBed = admission.getCurrentBed();
        if ( currentBed == null ) {
            return null;
        }
        return currentBed.getId();
    }

    private String entityWardName(Admission admission) {
        Ward ward = admission.getWard();
        if ( ward == null ) {
            return null;
        }
        return ward.getName();
    }

    private String entityCurrentBedBedNumber(Admission admission) {
        WardBed currentBed = admission.getCurrentBed();
        if ( currentBed == null ) {
            return null;
        }
        return currentBed.getBedNumber();
    }

    private String entityCurrentBedRoomNumber(Admission admission) {
        WardBed currentBed = admission.getCurrentBed();
        if ( currentBed == null ) {
            return null;
        }
        return currentBed.getRoomNumber();
    }

    private String entityCurrentBedBedType(Admission admission) {
        WardBed currentBed = admission.getCurrentBed();
        if ( currentBed == null ) {
            return null;
        }
        return currentBed.getBedType();
    }
}
