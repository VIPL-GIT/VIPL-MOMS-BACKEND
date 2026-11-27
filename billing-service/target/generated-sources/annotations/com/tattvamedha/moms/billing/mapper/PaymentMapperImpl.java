package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.PaymentResponse;
import com.tattvamedha.moms.billing.entity.Deposit;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.Payment;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
import com.tattvamedha.moms.billing.entity.enums.PaymentStatus;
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
public class PaymentMapperImpl implements PaymentMapper {

    @Override
    public PaymentResponse toResponse(Payment entity) {
        if ( entity == null ) {
            return null;
        }

        UUID invoiceId = null;
        UUID depositId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String receiptNumber = null;
        UUID patientId = null;
        BigDecimal amount = null;
        PaymentMode paymentMode = null;
        String transactionReference = null;
        Instant receivedAt = null;
        UUID receivedBy = null;
        PaymentStatus status = null;
        String idempotencyKey = null;
        String reversalReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        invoiceId = entityInvoiceId( entity );
        depositId = entityDepositId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        receiptNumber = entity.getReceiptNumber();
        patientId = entity.getPatientId();
        amount = entity.getAmount();
        paymentMode = entity.getPaymentMode();
        transactionReference = entity.getTransactionReference();
        receivedAt = entity.getReceivedAt();
        receivedBy = entity.getReceivedBy();
        status = entity.getStatus();
        idempotencyKey = entity.getIdempotencyKey();
        reversalReason = entity.getReversalReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PaymentResponse paymentResponse = new PaymentResponse( id, tenantId, hospitalId, receiptNumber, invoiceId, patientId, amount, paymentMode, transactionReference, depositId, receivedAt, receivedBy, status, idempotencyKey, reversalReason, createdAt, updatedAt, version );

        return paymentResponse;
    }

    private UUID entityInvoiceId(Payment payment) {
        Invoice invoice = payment.getInvoice();
        if ( invoice == null ) {
            return null;
        }
        return invoice.getId();
    }

    private UUID entityDepositId(Payment payment) {
        Deposit deposit = payment.getDeposit();
        if ( deposit == null ) {
            return null;
        }
        return deposit.getId();
    }
}
