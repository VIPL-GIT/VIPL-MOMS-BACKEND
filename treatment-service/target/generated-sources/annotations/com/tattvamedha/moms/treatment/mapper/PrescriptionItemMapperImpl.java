package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.PrescriptionItemResponse;
import com.tattvamedha.moms.treatment.entity.Prescription;
import com.tattvamedha.moms.treatment.entity.PrescriptionItem;
import com.tattvamedha.moms.treatment.entity.enums.Route;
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
public class PrescriptionItemMapperImpl implements PrescriptionItemMapper {

    @Override
    public PrescriptionItemResponse toResponse(PrescriptionItem entity) {
        if ( entity == null ) {
            return null;
        }

        UUID prescriptionId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID medicineId = null;
        String medicineName = null;
        String genericName = null;
        String strength = null;
        String dosageForm = null;
        String dose = null;
        Route route = null;
        String frequency = null;
        Integer durationDays = null;
        Integer quantity = null;
        Integer dispensedQuantity = null;
        String instructions = null;
        Instant discontinuedAt = null;
        String discontinueReason = null;
        String administrationTimes = null;
        Instant startAt = null;
        Instant stopAt = null;
        boolean prn = false;
        String prnInstructions = null;
        boolean infusion = false;
        String infusionRate = null;
        String infusionVolume = null;
        Instant heldAt = null;
        String holdReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        prescriptionId = entityPrescriptionId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        medicineId = entity.getMedicineId();
        medicineName = entity.getMedicineName();
        genericName = entity.getGenericName();
        strength = entity.getStrength();
        dosageForm = entity.getDosageForm();
        dose = entity.getDose();
        route = entity.getRoute();
        frequency = entity.getFrequency();
        durationDays = entity.getDurationDays();
        quantity = entity.getQuantity();
        dispensedQuantity = entity.getDispensedQuantity();
        instructions = entity.getInstructions();
        discontinuedAt = entity.getDiscontinuedAt();
        discontinueReason = entity.getDiscontinueReason();
        administrationTimes = entity.getAdministrationTimes();
        startAt = entity.getStartAt();
        stopAt = entity.getStopAt();
        prn = entity.isPrn();
        prnInstructions = entity.getPrnInstructions();
        infusion = entity.isInfusion();
        infusionRate = entity.getInfusionRate();
        infusionVolume = entity.getInfusionVolume();
        heldAt = entity.getHeldAt();
        holdReason = entity.getHoldReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PrescriptionItemResponse prescriptionItemResponse = new PrescriptionItemResponse( id, tenantId, hospitalId, prescriptionId, medicineId, medicineName, genericName, strength, dosageForm, dose, route, frequency, durationDays, quantity, dispensedQuantity, instructions, discontinuedAt, discontinueReason, administrationTimes, startAt, stopAt, prn, prnInstructions, infusion, infusionRate, infusionVolume, heldAt, holdReason, createdAt, updatedAt, version );

        return prescriptionItemResponse;
    }

    private UUID entityPrescriptionId(PrescriptionItem prescriptionItem) {
        Prescription prescription = prescriptionItem.getPrescription();
        if ( prescription == null ) {
            return null;
        }
        return prescription.getId();
    }
}
