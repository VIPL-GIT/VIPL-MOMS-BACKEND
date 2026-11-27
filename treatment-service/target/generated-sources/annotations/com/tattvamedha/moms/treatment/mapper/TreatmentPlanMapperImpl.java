package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.request.TreatmentPlanRequest;
import com.tattvamedha.moms.treatment.dto.response.TreatmentPlanResponse;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.TreatmentPlan;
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
public class TreatmentPlanMapperImpl implements TreatmentPlanMapper {

    @Override
    public TreatmentPlanResponse toResponse(TreatmentPlan entity) {
        if ( entity == null ) {
            return null;
        }

        UUID encounterId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID patientId = null;
        String plan = null;
        String goals = null;
        LocalDate startDate = null;
        LocalDate endDate = null;
        boolean active = false;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        encounterId = entityEncounterId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        patientId = entity.getPatientId();
        plan = entity.getPlan();
        goals = entity.getGoals();
        startDate = entity.getStartDate();
        endDate = entity.getEndDate();
        active = entity.isActive();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        TreatmentPlanResponse treatmentPlanResponse = new TreatmentPlanResponse( id, tenantId, hospitalId, encounterId, patientId, plan, goals, startDate, endDate, active, createdAt, updatedAt, version );

        return treatmentPlanResponse;
    }

    @Override
    public TreatmentPlan toEntity(TreatmentPlanRequest request) {
        if ( request == null ) {
            return null;
        }

        TreatmentPlan treatmentPlan = new TreatmentPlan();

        treatmentPlan.setPlan( request.plan() );
        treatmentPlan.setGoals( request.goals() );
        treatmentPlan.setStartDate( request.startDate() );
        treatmentPlan.setEndDate( request.endDate() );

        return treatmentPlan;
    }

    @Override
    public void update(TreatmentPlanRequest request, TreatmentPlan entity) {
        if ( request == null ) {
            return;
        }

        entity.setPlan( request.plan() );
        entity.setGoals( request.goals() );
        entity.setStartDate( request.startDate() );
        entity.setEndDate( request.endDate() );
    }

    private UUID entityEncounterId(TreatmentPlan treatmentPlan) {
        Encounter encounter = treatmentPlan.getEncounter();
        if ( encounter == null ) {
            return null;
        }
        return encounter.getId();
    }
}
