package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.PharmacyPrescriptionResponse;
import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescription;
import com.tattvamedha.moms.pharmacy.entity.enums.RxStatus;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:36:59+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class PharmacyPrescriptionMapperImpl implements PharmacyPrescriptionMapper {

    @Override
    public PharmacyPrescriptionResponse toResponse(PharmacyPrescription entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID prescriptionId = null;
        String prescriptionNumber = null;
        UUID encounterId = null;
        UUID admissionId = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        UUID prescriberId = null;
        String prescriberName = null;
        Instant issuedAt = null;
        RxStatus status = null;
        String cancellationReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        prescriptionId = entity.getPrescriptionId();
        prescriptionNumber = entity.getPrescriptionNumber();
        encounterId = entity.getEncounterId();
        admissionId = entity.getAdmissionId();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        prescriberId = entity.getPrescriberId();
        prescriberName = entity.getPrescriberName();
        issuedAt = entity.getIssuedAt();
        status = entity.getStatus();
        cancellationReason = entity.getCancellationReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PharmacyPrescriptionResponse pharmacyPrescriptionResponse = new PharmacyPrescriptionResponse( id, tenantId, hospitalId, prescriptionId, prescriptionNumber, encounterId, admissionId, patientId, patientName, patientUhid, prescriberId, prescriberName, issuedAt, status, cancellationReason, createdAt, updatedAt, version );

        return pharmacyPrescriptionResponse;
    }
}
