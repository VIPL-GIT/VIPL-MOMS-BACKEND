package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.DepositResponse;
import com.tattvamedha.moms.billing.entity.Deposit;
import com.tattvamedha.moms.billing.entity.enums.DepositStatus;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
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
public class DepositMapperImpl implements DepositMapper {

    @Override
    public DepositResponse toResponse(Deposit entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String depositNumber = null;
        UUID patientId = null;
        String patientName = null;
        UUID admissionId = null;
        BigDecimal amount = null;
        BigDecimal balance = null;
        PaymentMode paymentMode = null;
        String transactionReference = null;
        Instant receivedAt = null;
        DepositStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        depositNumber = entity.getDepositNumber();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        admissionId = entity.getAdmissionId();
        amount = entity.getAmount();
        balance = entity.getBalance();
        paymentMode = entity.getPaymentMode();
        transactionReference = entity.getTransactionReference();
        receivedAt = entity.getReceivedAt();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        DepositResponse depositResponse = new DepositResponse( id, tenantId, hospitalId, depositNumber, patientId, patientName, admissionId, amount, balance, paymentMode, transactionReference, receivedAt, status, createdAt, updatedAt, version );

        return depositResponse;
    }
}
