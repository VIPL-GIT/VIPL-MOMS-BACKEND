package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.DoctorRoundResponse;
import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.DoctorRound;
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
public class DoctorRoundMapperImpl implements DoctorRoundMapper {

    @Override
    public DoctorRoundResponse toResponse(DoctorRound entity) {
        if ( entity == null ) {
            return null;
        }

        UUID admissionId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID doctorId = null;
        String doctorName = null;
        Instant roundAt = null;
        String findings = null;
        String plan = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        admissionId = entityAdmissionId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        doctorId = entity.getDoctorId();
        doctorName = entity.getDoctorName();
        roundAt = entity.getRoundAt();
        findings = entity.getFindings();
        plan = entity.getPlan();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        DoctorRoundResponse doctorRoundResponse = new DoctorRoundResponse( id, tenantId, hospitalId, admissionId, doctorId, doctorName, roundAt, findings, plan, createdAt, updatedAt, version );

        return doctorRoundResponse;
    }

    private UUID entityAdmissionId(DoctorRound doctorRound) {
        Admission admission = doctorRound.getAdmission();
        if ( admission == null ) {
            return null;
        }
        return admission.getId();
    }
}
