package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.request.ReferralRequest;
import com.tattvamedha.moms.treatment.dto.response.ReferralResponse;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.Referral;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.ReferralStatus;
import com.tattvamedha.moms.treatment.entity.enums.ReferralType;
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
public class ReferralMapperImpl implements ReferralMapper {

    @Override
    public ReferralResponse toResponse(Referral entity) {
        if ( entity == null ) {
            return null;
        }

        UUID encounterId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID patientId = null;
        ReferralType referralType = null;
        UUID toDepartmentId = null;
        UUID toDoctorId = null;
        String externalFacility = null;
        String reason = null;
        OrderPriority priority = null;
        ReferralStatus status = null;
        UUID referringDoctorId = null;
        String referringDoctorName = null;
        String patientName = null;
        String patientUhid = null;
        String toDepartmentName = null;
        String toDoctorName = null;
        Instant respondedAt = null;
        String responseNote = null;
        Instant completedAt = null;
        UUID seenEncounterId = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        encounterId = entityEncounterId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        patientId = entity.getPatientId();
        referralType = entity.getReferralType();
        toDepartmentId = entity.getToDepartmentId();
        toDoctorId = entity.getToDoctorId();
        externalFacility = entity.getExternalFacility();
        reason = entity.getReason();
        priority = entity.getPriority();
        status = entity.getStatus();
        referringDoctorId = entity.getReferringDoctorId();
        referringDoctorName = entity.getReferringDoctorName();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        toDepartmentName = entity.getToDepartmentName();
        toDoctorName = entity.getToDoctorName();
        respondedAt = entity.getRespondedAt();
        responseNote = entity.getResponseNote();
        completedAt = entity.getCompletedAt();
        seenEncounterId = entity.getSeenEncounterId();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ReferralResponse referralResponse = new ReferralResponse( id, tenantId, hospitalId, encounterId, patientId, referralType, toDepartmentId, toDoctorId, externalFacility, reason, priority, status, referringDoctorId, referringDoctorName, patientName, patientUhid, toDepartmentName, toDoctorName, respondedAt, responseNote, completedAt, seenEncounterId, createdAt, updatedAt, version );

        return referralResponse;
    }

    @Override
    public Referral toEntity(ReferralRequest request) {
        if ( request == null ) {
            return null;
        }

        Referral referral = new Referral();

        referral.setReferralType( request.referralType() );
        referral.setToDepartmentId( request.toDepartmentId() );
        referral.setToDoctorId( request.toDoctorId() );
        referral.setExternalFacility( request.externalFacility() );
        referral.setReason( request.reason() );
        referral.setPriority( request.priority() );

        return referral;
    }

    @Override
    public void update(ReferralRequest request, Referral entity) {
        if ( request == null ) {
            return;
        }

        entity.setReferralType( request.referralType() );
        entity.setToDepartmentId( request.toDepartmentId() );
        entity.setToDoctorId( request.toDoctorId() );
        entity.setExternalFacility( request.externalFacility() );
        entity.setReason( request.reason() );
        entity.setPriority( request.priority() );
    }

    private UUID entityEncounterId(Referral referral) {
        Encounter encounter = referral.getEncounter();
        if ( encounter == null ) {
            return null;
        }
        return encounter.getId();
    }
}
