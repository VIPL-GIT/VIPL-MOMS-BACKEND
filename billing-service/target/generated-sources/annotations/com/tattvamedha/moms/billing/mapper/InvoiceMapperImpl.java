package com.tattvamedha.moms.billing.mapper;

import com.tattvamedha.moms.billing.dto.response.InvoiceResponse;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceType;
import com.tattvamedha.moms.billing.entity.enums.PayerType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:38:29+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class InvoiceMapperImpl implements InvoiceMapper {

    @Override
    public InvoiceResponse toResponse(Invoice entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String invoiceNumber = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        UUID encounterId = null;
        UUID admissionId = null;
        InvoiceType invoiceType = null;
        PayerType payerType = null;
        InvoiceStatus status = null;
        BigDecimal subtotal = null;
        BigDecimal discountAmount = null;
        String discountReason = null;
        UUID discountApprovedBy = null;
        BigDecimal taxAmount = null;
        BigDecimal totalAmount = null;
        BigDecimal paidAmount = null;
        BigDecimal refundedAmount = null;
        BigDecimal balanceDue = null;
        Instant issuedAt = null;
        LocalDate dueDate = null;
        Instant cancelledAt = null;
        String cancellationReason = null;
        String notes = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        invoiceNumber = entity.getInvoiceNumber();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        encounterId = entity.getEncounterId();
        admissionId = entity.getAdmissionId();
        invoiceType = entity.getInvoiceType();
        payerType = entity.getPayerType();
        status = entity.getStatus();
        subtotal = entity.getSubtotal();
        discountAmount = entity.getDiscountAmount();
        discountReason = entity.getDiscountReason();
        discountApprovedBy = entity.getDiscountApprovedBy();
        taxAmount = entity.getTaxAmount();
        totalAmount = entity.getTotalAmount();
        paidAmount = entity.getPaidAmount();
        refundedAmount = entity.getRefundedAmount();
        balanceDue = entity.getBalanceDue();
        issuedAt = entity.getIssuedAt();
        dueDate = entity.getDueDate();
        cancelledAt = entity.getCancelledAt();
        cancellationReason = entity.getCancellationReason();
        notes = entity.getNotes();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        InvoiceResponse invoiceResponse = new InvoiceResponse( id, tenantId, hospitalId, invoiceNumber, patientId, patientName, patientUhid, encounterId, admissionId, invoiceType, payerType, status, subtotal, discountAmount, discountReason, discountApprovedBy, taxAmount, totalAmount, paidAmount, refundedAmount, balanceDue, issuedAt, dueDate, cancelledAt, cancellationReason, notes, createdAt, updatedAt, version );

        return invoiceResponse;
    }
}
