package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.DispensationLineResponse;
import com.tattvamedha.moms.pharmacy.entity.Dispensation;
import com.tattvamedha.moms.pharmacy.entity.DispensationLine;
import com.tattvamedha.moms.pharmacy.entity.MedicineBatch;
import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescriptionItem;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:36:59+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class DispensationLineMapperImpl implements DispensationLineMapper {

    @Override
    public DispensationLineResponse toResponse(DispensationLine entity) {
        if ( entity == null ) {
            return null;
        }

        UUID dispensationId = null;
        UUID prescriptionItemId = null;
        UUID batchId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String medicineName = null;
        String batchNumber = null;
        LocalDate expiryDate = null;
        Integer quantity = null;
        Integer returnedQuantity = null;
        BigDecimal unitPrice = null;
        BigDecimal gstPercent = null;
        BigDecimal lineAmount = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        dispensationId = entityDispensationId( entity );
        prescriptionItemId = entityPrescriptionItemId( entity );
        batchId = entityBatchId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        medicineName = entity.getMedicineName();
        batchNumber = entity.getBatchNumber();
        expiryDate = entity.getExpiryDate();
        quantity = entity.getQuantity();
        returnedQuantity = entity.getReturnedQuantity();
        unitPrice = entity.getUnitPrice();
        gstPercent = entity.getGstPercent();
        lineAmount = entity.getLineAmount();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        DispensationLineResponse dispensationLineResponse = new DispensationLineResponse( id, tenantId, hospitalId, dispensationId, prescriptionItemId, batchId, medicineName, batchNumber, expiryDate, quantity, returnedQuantity, unitPrice, gstPercent, lineAmount, createdAt, updatedAt, version );

        return dispensationLineResponse;
    }

    private UUID entityDispensationId(DispensationLine dispensationLine) {
        Dispensation dispensation = dispensationLine.getDispensation();
        if ( dispensation == null ) {
            return null;
        }
        return dispensation.getId();
    }

    private UUID entityPrescriptionItemId(DispensationLine dispensationLine) {
        PharmacyPrescriptionItem prescriptionItem = dispensationLine.getPrescriptionItem();
        if ( prescriptionItem == null ) {
            return null;
        }
        return prescriptionItem.getId();
    }

    private UUID entityBatchId(DispensationLine dispensationLine) {
        MedicineBatch batch = dispensationLine.getBatch();
        if ( batch == null ) {
            return null;
        }
        return batch.getId();
    }
}
