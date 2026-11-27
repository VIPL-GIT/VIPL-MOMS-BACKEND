package com.tattvamedha.moms.pharmacy.mapper;

import com.tattvamedha.moms.pharmacy.dto.response.DispensationResponse;
import com.tattvamedha.moms.pharmacy.entity.Dispensation;
import com.tattvamedha.moms.pharmacy.entity.PharmacyPrescription;
import com.tattvamedha.moms.pharmacy.entity.PharmacyStore;
import com.tattvamedha.moms.pharmacy.entity.enums.DispensationStatus;
import java.math.BigDecimal;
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
public class DispensationMapperImpl implements DispensationMapper {

    @Override
    public DispensationResponse toResponse(Dispensation entity) {
        if ( entity == null ) {
            return null;
        }

        UUID prescriptionId = null;
        UUID storeId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String dispensationNumber = null;
        UUID patientId = null;
        Instant dispensedAt = null;
        UUID dispensedBy = null;
        BigDecimal totalAmount = null;
        DispensationStatus status = null;
        String counsellingNotes = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        prescriptionId = entityPrescriptionId( entity );
        storeId = entityStoreId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        dispensationNumber = entity.getDispensationNumber();
        patientId = entity.getPatientId();
        dispensedAt = entity.getDispensedAt();
        dispensedBy = entity.getDispensedBy();
        totalAmount = entity.getTotalAmount();
        status = entity.getStatus();
        counsellingNotes = entity.getCounsellingNotes();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        DispensationResponse dispensationResponse = new DispensationResponse( id, tenantId, hospitalId, dispensationNumber, prescriptionId, storeId, patientId, dispensedAt, dispensedBy, totalAmount, status, counsellingNotes, createdAt, updatedAt, version );

        return dispensationResponse;
    }

    private UUID entityPrescriptionId(Dispensation dispensation) {
        PharmacyPrescription prescription = dispensation.getPrescription();
        if ( prescription == null ) {
            return null;
        }
        return prescription.getId();
    }

    private UUID entityStoreId(Dispensation dispensation) {
        PharmacyStore store = dispensation.getStore();
        if ( store == null ) {
            return null;
        }
        return store.getId();
    }
}
