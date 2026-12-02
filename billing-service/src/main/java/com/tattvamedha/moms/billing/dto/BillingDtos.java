package com.tattvamedha.moms.billing.dto;

import com.tattvamedha.moms.billing.dto.response.InvoiceLineResponse;
import com.tattvamedha.moms.billing.dto.response.InvoiceResponse;
import com.tattvamedha.moms.billing.dto.response.PaymentResponse;
import com.tattvamedha.moms.billing.entity.enums.ClaimStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceType;
import com.tattvamedha.moms.billing.entity.enums.PayerType;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class BillingDtos {

    private BillingDtos() {
    }

    public record GenerateInvoiceRequest(
            @NotNull(message = "Patient is required") UUID patientId,
            UUID encounterId,
            UUID admissionId,
            @NotNull(message = "Invoice type is required") InvoiceType invoiceType,
            PayerType payerType,
            List<UUID> chargeIds,
            LocalDate dueDate,
            @Size(max = 1000) String notes,
            UUID accountId,
            boolean finalBill) {
    }

    public record DiscountRequest(
            @NotNull @DecimalMin(value = "0.00", message = "Discount cannot be negative") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotBlank(message = "Discount reason is required") @Size(max = 500) String reason,
            boolean requestApproval) {
    }

    public record PaymentRequest(
            @NotNull @DecimalMin(value = "0.01", message = "Amount must be greater than zero") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull(message = "Payment mode is required") PaymentMode paymentMode,
            @Size(max = 100) String transactionReference,
            UUID depositId) {
    }

    public record ReasonRequest(@NotBlank(message = "Reason is required") @Size(max = 500) String reason) {
    }

    public record RefundRequest(
            @NotNull UUID paymentId,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull PaymentMode refundMode,
            @NotBlank(message = "Refund reason is required") @Size(max = 500) String reason) {
    }

    public record RefundPaidRequest(@Size(max = 100) String transactionReference) {
    }

    public record DepositRequest(
            @NotNull UUID patientId,
            @NotBlank @Size(max = 200) String patientName,
            UUID admissionId,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull PaymentMode paymentMode,
            @Size(max = 100) String transactionReference) {
    }

    public record ClaimRequest(
            @NotNull UUID invoiceId,
            @NotBlank @Size(max = 200) String insurerName,
            @Size(max = 200) String tpaName,
            @NotBlank @Size(max = 100) String policyNumber,
            @Size(max = 100) String preAuthorizationNumber,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 12, fraction = 2) BigDecimal claimedAmount) {
    }

    public record ClaimTransitionRequest(
            @NotNull ClaimStatus status,
            @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal approvedAmount,
            @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal settledAmount,
            @Size(max = 1000) String remarks) {
    }

    public record InvoiceDetail(InvoiceResponse invoice, List<InvoiceLineResponse> lines, List<PaymentResponse> payments,
                                List<CreditNoteView> creditNotes, String accountNumber, BigDecimal refundableAmount) {
    }

    /** A credit note against an invoice. */
    public record CreditNoteView(UUID id, String creditNoteNumber, UUID accountId, UUID invoiceId, BigDecimal amount, String reason,
                                 String issuedByName, java.time.Instant issuedAt, List<CreditNoteLineView> lines) {
    }

    public record CreditNoteLineView(UUID chargeId, UUID originalChargeId, String description, BigDecimal amount) {
    }

    public record AdmissionBalance(UUID admissionId, BigDecimal unbilledAmount, BigDecimal invoicedAmount,
                                   BigDecimal paidAmount, BigDecimal balanceDue, BigDecimal availableDeposit, boolean cleared,
                                   String accountStatus, BigDecimal payerReceivable, String message) {
    }
}
