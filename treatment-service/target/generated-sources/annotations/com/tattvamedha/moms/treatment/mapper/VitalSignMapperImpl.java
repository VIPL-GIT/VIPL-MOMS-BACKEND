package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.VitalSignResponse;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.VitalSign;
import java.math.BigDecimal;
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
public class VitalSignMapperImpl implements VitalSignMapper {

    @Override
    public VitalSignResponse toResponse(VitalSign entity) {
        if ( entity == null ) {
            return null;
        }

        UUID encounterId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID patientId = null;
        Instant recordedAt = null;
        BigDecimal temperatureCelsius = null;
        Integer pulseRate = null;
        Integer respiratoryRate = null;
        Integer systolicBp = null;
        Integer diastolicBp = null;
        Integer spo2Percent = null;
        BigDecimal heightCm = null;
        BigDecimal weightKg = null;
        BigDecimal bmi = null;
        Integer painScore = null;
        Integer bloodGlucoseMgDl = null;
        String notes = null;
        UUID recordedBy = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        encounterId = entityEncounterId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        patientId = entity.getPatientId();
        recordedAt = entity.getRecordedAt();
        temperatureCelsius = entity.getTemperatureCelsius();
        pulseRate = entity.getPulseRate();
        respiratoryRate = entity.getRespiratoryRate();
        systolicBp = entity.getSystolicBp();
        diastolicBp = entity.getDiastolicBp();
        spo2Percent = entity.getSpo2Percent();
        heightCm = entity.getHeightCm();
        weightKg = entity.getWeightKg();
        bmi = entity.getBmi();
        painScore = entity.getPainScore();
        bloodGlucoseMgDl = entity.getBloodGlucoseMgDl();
        notes = entity.getNotes();
        recordedBy = entity.getRecordedBy();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        VitalSignResponse vitalSignResponse = new VitalSignResponse( id, tenantId, hospitalId, encounterId, patientId, recordedAt, temperatureCelsius, pulseRate, respiratoryRate, systolicBp, diastolicBp, spo2Percent, heightCm, weightKg, bmi, painScore, bloodGlucoseMgDl, notes, recordedBy, createdAt, updatedAt, version );

        return vitalSignResponse;
    }

    private UUID entityEncounterId(VitalSign vitalSign) {
        Encounter encounter = vitalSign.getEncounter();
        if ( encounter == null ) {
            return null;
        }
        return encounter.getId();
    }
}
