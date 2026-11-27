package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.RefundResponse;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.Payment;
import com.tattvamedha.moms.billing.entity.Refund;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
import com.tattvamedha.moms.billing.entity.enums.RefundStatus;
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
public class RefundMapperImpl implements RefundMapper {

    @Override
    public RefundResponse toResponse(Refund entity) {
        if ( entity == null ) {
            return null;
        }

        UUID invoiceId = null;
        UUID paymentId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String refundNumber = null;
        BigDecimal amount = null;
        String reason = null;
        PaymentMode refundMode = null;
        RefundStatus status = null;
        UUID requestedBy = null;
        UUID approvedBy = null;
        Instant approvedAt = null;
        Instant paidAt = null;
        String transactionReference = null;
        String rejectionReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        invoiceId = entityInvoiceId( entity );
        paymentId = entityPaymentId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        refundNumber = entity.getRefundNumber();
        amount = entity.getAmount();
        reason = entity.getReason();
        refundMode = entity.getRefundMode();
        status = entity.getStatus();
        requestedBy = entity.getRequestedBy();
        approvedBy = entity.getApprovedBy();
        approvedAt = entity.getApprovedAt();
        paidAt = entity.getPaidAt();
        transactionReference = entity.getTransactionReference();
        rejectionReason = entity.getRejectionReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        RefundResponse refundResponse = new RefundResponse( id, tenantId, hospitalId, refundNumber, invoiceId, paymentId, amount, reason, refundMode, status, requestedBy, approvedBy, approvedAt, paidAt, transactionReference, rejectionReason, createdAt, updatedAt, version );

        return refundResponse;
    }

    private UUID entityInvoiceId(Refund refund) {
        Invoice invoice = refund.getInvoice();
        if ( invoice == null ) {
            return null;
        }
        return invoice.getId();
    }

    private UUID entityPaymentId(Refund refund) {
        Payment payment = refund.getPayment();
        if ( payment == null ) {
            return null;
        }
        return payment.getId();
    }
}
