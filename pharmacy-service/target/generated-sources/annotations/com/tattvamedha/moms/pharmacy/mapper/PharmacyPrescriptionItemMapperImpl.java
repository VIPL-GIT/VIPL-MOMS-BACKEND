package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.PharmacyPrescriptionItemResponse;
import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescription;
import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescriptionItem;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:37:00+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class PharmacyPrescriptionItemMapperImpl implements PharmacyPrescriptionItemMapper {

    @Override
    public PharmacyPrescriptionItemResponse toResponse(PharmacyPrescriptionItem entity) {
        if ( entity == null ) {
            return null;
        }

        UUID prescriptionId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID prescriptionItemId = null;
        UUID medicineId = null;
        String medicineName = null;
        String dose = null;
        String route = null;
        String frequency = null;
        Integer durationDays = null;
        String instructions = null;
        Integer quantityPrescribed = null;
        Integer quantityDispensed = null;
        Integer quantityReturned = null;
        Instant discontinuedAt = null;
        String discontinueReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        prescriptionId = entityPrescriptionId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        prescriptionItemId = entity.getPrescriptionItemId();
        medicineId = entity.getMedicineId();
        medicineName = entity.getMedicineName();
        dose = entity.getDose();
        route = entity.getRoute();
        frequency = entity.getFrequency();
        durationDays = entity.getDurationDays();
        instructions = entity.getInstructions();
        quantityPrescribed = entity.getQuantityPrescribed();
        quantityDispensed = entity.getQuantityDispensed();
        quantityReturned = entity.getQuantityReturned();
        discontinuedAt = entity.getDiscontinuedAt();
        discontinueReason = entity.getDiscontinueReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PharmacyPrescriptionItemResponse pharmacyPrescriptionItemResponse = new PharmacyPrescriptionItemResponse( id, tenantId, hospitalId, prescriptionId, prescriptionItemId, medicineId, medicineName, dose, route, frequency, durationDays, instructions, quantityPrescribed, quantityDispensed, quantityReturned, discontinuedAt, discontinueReason, createdAt, updatedAt, version );

        return pharmacyPrescriptionItemResponse;
    }

    private UUID entityPrescriptionId(PharmacyPrescriptionItem pharmacyPrescriptionItem) {
        PharmacyPrescription prescription = pharmacyPrescriptionItem.getPrescription();
        if ( prescription == null ) {
            return null;
        }
        return prescription.getId();
    }
}
