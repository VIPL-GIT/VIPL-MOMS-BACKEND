package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.InsuranceClaimResponse;
import com.tattvamedha.moms.billing.entity.InsuranceClaim;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.enums.ClaimStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:38:30+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class InsuranceClaimMapperImpl implements InsuranceClaimMapper {

    @Override
    public InsuranceClaimResponse toResponse(InsuranceClaim entity) {
        if ( entity == null ) {
            return null;
        }

        UUID invoiceId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String claimNumber = null;
        UUID patientId = null;
        String insurerName = null;
        String tpaName = null;
        String policyNumber = null;
        String preAuthorizationNumber = null;
        BigDecimal claimedAmount = null;
        BigDecimal approvedAmount = null;
        BigDecimal settledAmount = null;
        ClaimStatus status = null;
        Instant submittedAt = null;
        Instant settledAt = null;
        String remarks = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        invoiceId = entityInvoiceId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        claimNumber = entity.getClaimNumber();
        patientId = entity.getPatientId();
        insurerName = entity.getInsurerName();
        tpaName = entity.getTpaName();
        policyNumber = entity.getPolicyNumber();
        preAuthorizationNumber = entity.getPreAuthorizationNumber();
        claimedAmount = entity.getClaimedAmount();
        approvedAmount = entity.getApprovedAmount();
        settledAmount = entity.getSettledAmount();
        status = entity.getStatus();
        submittedAt = entity.getSubmittedAt();
        settledAt = entity.getSettledAt();
        remarks = entity.getRemarks();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        InsuranceClaimResponse insuranceClaimResponse = new InsuranceClaimResponse( id, tenantId, hospitalId, claimNumber, invoiceId, patientId, insurerName, tpaName, policyNumber, preAuthorizationNumber, claimedAmount, approvedAmount, settledAmount, status, submittedAt, settledAt, remarks, createdAt, updatedAt, version );

        return insuranceClaimResponse;
    }

    private UUID entityInvoiceId(InsuranceClaim insuranceClaim) {
        Invoice invoice = insuranceClaim.getInvoice();
        if ( invoice == null ) {
            return null;
        }
        return invoice.getId();
    }
}
