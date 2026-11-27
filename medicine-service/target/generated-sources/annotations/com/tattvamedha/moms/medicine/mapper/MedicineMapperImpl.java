package com.tattvamedha.moms.medicine.mapper;

import com.tattvamedha.moms.medicine.dto.request.MedicineRequest;
import com.tattvamedha.moms.medicine.dto.response.MedicineResponse;
import com.tattvamedha.moms.medicine.entity.Medicine;
import com.tattvamedha.moms.medicine.entity.enums.DosageForm;
import com.tattvamedha.moms.medicine.entity.enums.MedicineStatus;
import com.tattvamedha.moms.medicine.entity.enums.ScheduleCategory;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:36:41+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class MedicineMapperImpl implements MedicineMapper {

    @Override
    public MedicineResponse toResponse(Medicine entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        String medicineCode = null;
        String name = null;
        String genericName = null;
        String brandName = null;
        String manufacturer = null;
        String strength = null;
        DosageForm dosageForm = null;
        String unitOfIssue = null;
        ScheduleCategory scheduleCategory = null;
        boolean controlledSubstance = false;
        boolean highAlert = false;
        boolean requiresColdChain = false;
        String hsnCode = null;
        BigDecimal gstPercent = null;
        BigDecimal mrp = null;
        UUID billingServiceId = null;
        String warnings = null;
        MedicineStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;
        UUID imageFileId = null;

        id = entity.getId();
        tenantId = entity.getTenantId();
        medicineCode = entity.getMedicineCode();
        name = entity.getName();
        genericName = entity.getGenericName();
        brandName = entity.getBrandName();
        manufacturer = entity.getManufacturer();
        strength = entity.getStrength();
        dosageForm = entity.getDosageForm();
        unitOfIssue = entity.getUnitOfIssue();
        scheduleCategory = entity.getScheduleCategory();
        controlledSubstance = entity.isControlledSubstance();
        highAlert = entity.isHighAlert();
        requiresColdChain = entity.isRequiresColdChain();
        hsnCode = entity.getHsnCode();
        gstPercent = entity.getGstPercent();
        mrp = entity.getMrp();
        billingServiceId = entity.getBillingServiceId();
        warnings = entity.getWarnings();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();
        imageFileId = entity.getImageFileId();

        MedicineResponse medicineResponse = new MedicineResponse( id, tenantId, medicineCode, name, genericName, brandName, manufacturer, strength, dosageForm, unitOfIssue, scheduleCategory, controlledSubstance, highAlert, requiresColdChain, hsnCode, gstPercent, mrp, billingServiceId, warnings, status, createdAt, updatedAt, version, imageFileId );

        return medicineResponse;
    }

    @Override
    public Medicine toEntity(MedicineRequest request) {
        if ( request == null ) {
            return null;
        }

        Medicine medicine = new Medicine();

        medicine.setMedicineCode( request.medicineCode() );
        medicine.setName( request.name() );
        medicine.setGenericName( request.genericName() );
        medicine.setBrandName( request.brandName() );
        medicine.setManufacturer( request.manufacturer() );
        medicine.setStrength( request.strength() );
        medicine.setDosageForm( request.dosageForm() );
        medicine.setUnitOfIssue( request.unitOfIssue() );
        medicine.setScheduleCategory( request.scheduleCategory() );
        if ( request.controlledSubstance() != null ) {
            medicine.setControlledSubstance( request.controlledSubstance() );
        }
        if ( request.highAlert() != null ) {
            medicine.setHighAlert( request.highAlert() );
        }
        if ( request.requiresColdChain() != null ) {
            medicine.setRequiresColdChain( request.requiresColdChain() );
        }
        medicine.setHsnCode( request.hsnCode() );
        medicine.setGstPercent( request.gstPercent() );
        medicine.setMrp( request.mrp() );
        medicine.setBillingServiceId( request.billingServiceId() );
        medicine.setWarnings( request.warnings() );

        return medicine;
    }

    @Override
    public void update(MedicineRequest request, Medicine entity) {
        if ( request == null ) {
            return;
        }

        entity.setName( request.name() );
        entity.setGenericName( request.genericName() );
        entity.setBrandName( request.brandName() );
        entity.setManufacturer( request.manufacturer() );
        entity.setStrength( request.strength() );
        entity.setDosageForm( request.dosageForm() );
        entity.setUnitOfIssue( request.unitOfIssue() );
        entity.setScheduleCategory( request.scheduleCategory() );
        if ( request.controlledSubstance() != null ) {
            entity.setControlledSubstance( request.controlledSubstance() );
        }
        if ( request.highAlert() != null ) {
            entity.setHighAlert( request.highAlert() );
        }
        if ( request.requiresColdChain() != null ) {
            entity.setRequiresColdChain( request.requiresColdChain() );
        }
        entity.setHsnCode( request.hsnCode() );
        entity.setGstPercent( request.gstPercent() );
        entity.setMrp( request.mrp() );
        entity.setBillingServiceId( request.billingServiceId() );
        entity.setWarnings( request.warnings() );
    }
}
