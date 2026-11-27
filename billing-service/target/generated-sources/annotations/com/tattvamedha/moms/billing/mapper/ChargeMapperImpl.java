package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.ChargeResponse;
import com.tattvamedha.moms.billing.entity.Charge;
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:38:29+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class ChargeMapperImpl implements ChargeMapper {

    @Override
    public ChargeResponse toResponse(Charge entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String idempotencyKey = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        UUID encounterId = null;
        UUID admissionId = null;
        String sourceService = null;
        String sourceType = null;
        UUID sourceId = null;
        UUID serviceId = null;
        String serviceCode = null;
        String description = null;
        String chargeCategory = null;
        BigDecimal quantity = null;
        BigDecimal unitPrice = null;
        BigDecimal taxPercent = null;
        String hsnSacCode = null;
        boolean discountAllowed = false;
        BigDecimal grossAmount = null;
        BigDecimal taxAmount = null;
        BigDecimal netAmount = null;
        UUID departmentId = null;
        UUID orderedByStaffId = null;
        Instant chargedAt = null;
        ChargeStatus status = null;
        UUID reversalOfId = null;
        String cancellationReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        idempotencyKey = entity.getIdempotencyKey();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        encounterId = entity.getEncounterId();
        admissionId = entity.getAdmissionId();
        sourceService = entity.getSourceService();
        sourceType = entity.getSourceType();
        sourceId = entity.getSourceId();
        serviceId = entity.getServiceId();
        serviceCode = entity.getServiceCode();
        description = entity.getDescription();
        chargeCategory = entity.getChargeCategory();
        quantity = entity.getQuantity();
        unitPrice = entity.getUnitPrice();
        taxPercent = entity.getTaxPercent();
        hsnSacCode = entity.getHsnSacCode();
        discountAllowed = entity.isDiscountAllowed();
        grossAmount = entity.getGrossAmount();
        taxAmount = entity.getTaxAmount();
        netAmount = entity.getNetAmount();
        departmentId = entity.getDepartmentId();
        orderedByStaffId = entity.getOrderedByStaffId();
        chargedAt = entity.getChargedAt();
        status = entity.getStatus();
        reversalOfId = entity.getReversalOfId();
        cancellationReason = entity.getCancellationReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ChargeResponse chargeResponse = new ChargeResponse( id, tenantId, hospitalId, idempotencyKey, patientId, patientName, patientUhid, encounterId, admissionId, sourceService, sourceType, sourceId, serviceId, serviceCode, description, chargeCategory, quantity, unitPrice, taxPercent, hsnSacCode, discountAllowed, grossAmount, taxAmount, netAmount, departmentId, orderedByStaffId, chargedAt, status, reversalOfId, cancellationReason, createdAt, updatedAt, version );

        return chargeResponse;
    }
}
