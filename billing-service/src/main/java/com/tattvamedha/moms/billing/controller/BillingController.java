package com.tattvamedha.moms.billing.controller;

import com.tattvamedha.moms.billing.dto.BillingDtos.AdmissionBalance;
import com.tattvamedha.moms.billing.dto.BillingDtos.ClaimRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.ClaimTransitionRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.DepositRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.DiscountRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.GenerateInvoiceRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.InvoiceDetail;
import com.tattvamedha.moms.billing.dto.BillingDtos.PaymentRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.ReasonRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.RefundPaidRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.RefundRequest;
import com.tattvamedha.moms.billing.dto.response.ChargeResponse;
import com.tattvamedha.moms.billing.dto.response.DepositResponse;
import com.tattvamedha.moms.billing.dto.response.InsuranceClaimResponse;
import com.tattvamedha.moms.billing.dto.response.InvoiceResponse;
import com.tattvamedha.moms.billing.dto.response.LedgerEntryResponse;
import com.tattvamedha.moms.billing.dto.response.RefundResponse;
import com.tattvamedha.moms.billing.entity.enums.RefundStatus;
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;
import com.tattvamedha.moms.billing.entity.enums.ClaimStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceType;
import com.tattvamedha.moms.billing.service.ChargeIntakeService;
import com.tattvamedha.moms.billing.service.InvoiceService;
import com.tattvamedha.moms.billing.service.PaymentService;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeCancellation;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/billing")
@Tag(name = "Billing")
@RequiredArgsConstructor
public class BillingController {

    private static final String READ = "hasAnyAuthority('billing.read', 'internal.service')";

    private final ChargeIntakeService intake;
    private final InvoiceService invoices;
    private final PaymentService payments;
    private final com.tattvamedha.moms.billing.service.InvoiceAttachmentService attachments;

    public record AttachmentRequest(@jakarta.validation.constraints.NotNull(message = "Choose the file to attach") UUID fileId) {
    }

    @PostMapping("/invoices/{id}/attachments")
    @PreAuthorize("hasAnyAuthority('billing.invoice.create', 'billing.payment.collect', 'billing.refund.approve', 'billing.claim.manage')")
    public ApiResponse<Void> addAttachment(@PathVariable UUID id, @Valid @RequestBody AttachmentRequest request) {
        attachments.add(id, request.fileId());
        return ApiResponse.ok("INVOICE_ATTACHMENT_ADDED", "File attached", null);
    }

    @DeleteMapping("/invoices/{id}/attachments/{fileId}")
    @PreAuthorize("hasAnyAuthority('billing.invoice.create', 'billing.payment.collect', 'billing.refund.approve', 'billing.claim.manage')")
    public ApiResponse<Void> removeAttachment(@PathVariable UUID id, @PathVariable UUID fileId) {
        attachments.remove(id, fileId);
        return ApiResponse.ok("INVOICE_ATTACHMENT_REMOVED", "File removed", null);
    }

    // ------------------------------------------------------------------ charges

    @GetMapping("/charges")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<ChargeResponse>> charges(@RequestParam(required = false) UUID patientId,
                                                             @RequestParam(required = false) UUID encounterId,
                                                             @RequestParam(required = false) UUID admissionId,
                                                             @RequestParam(required = false) ChargeStatus status,
                                                             @RequestParam(defaultValue = "0") int page,
                                                             @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(intake.list(patientId, encounterId, admissionId, status, page, size));
    }

    // ------------------------------------------------------------------ invoices

    @PostMapping("/invoices")
    @Operation(summary = "Draft an invoice from the patient's unbilled charges")
    @PreAuthorize("hasAuthority('billing.invoice.create')")
    public ResponseEntity<ApiResponse<InvoiceDetail>> generate(@Valid @RequestBody GenerateInvoiceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("INVOICE_CREATED", "Invoice drafted", invoices.generate(request)));
    }

    @GetMapping("/invoices")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<InvoiceResponse>> list(@RequestParam(required = false) UUID patientId,
                                                     @RequestParam(required = false) UUID accountId,
                                                     @RequestParam(required = false) String discountStatus,
                                                           @RequestParam(required = false) UUID admissionId,
                                                           @RequestParam(required = false) InvoiceStatus status,
                                                           @RequestParam(required = false) InvoiceType invoiceType,
                                                           @RequestParam(required = false) String q,
                                                           @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "20") int size,
                                                           @RequestParam(required = false) String sort) {
        return ApiResponse.ok(invoices.list(patientId, admissionId, accountId, status, invoiceType, discountStatus, q, page, size, sort));
    }

    @GetMapping("/invoices/{id}")
    @PreAuthorize(READ)
    public ApiResponse<InvoiceDetail> get(@PathVariable UUID id) {
        return ApiResponse.ok(invoices.get(id));
    }

    @PostMapping("/invoices/{id}/discount")
    @PreAuthorize("hasAuthority('billing.discount.apply')")
    public ApiResponse<InvoiceDetail> discount(@PathVariable UUID id, @Valid @RequestBody DiscountRequest request) {
        return ApiResponse.ok("INVOICE_DISCOUNT_APPLIED", "Discount applied", invoices.applyDiscount(id, request));
    }

    @PostMapping("/invoices/{id}/issue")
    @PreAuthorize("hasAuthority('billing.invoice.create')")
    public ApiResponse<InvoiceDetail> issue(@PathVariable UUID id) {
        return ApiResponse.ok("INVOICE_ISSUED", "Invoice issued", invoices.issue(id));
    }

    @PostMapping("/invoices/{id}/cancel")
    @PreAuthorize("hasAuthority('billing.invoice.cancel')")
    public ApiResponse<InvoiceDetail> cancel(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("INVOICE_CANCELLED", "Invoice cancelled", invoices.cancel(id, request.reason()));
    }

    // ------------------------------------------------------------------ payments & refunds

    @PostMapping("/invoices/{id}/payments")
    @Operation(summary = "Record a payment (requires Idempotency-Key header)")
    @PreAuthorize("hasAuthority('billing.payment.collect')")
    public ResponseEntity<ApiResponse<InvoiceDetail>> pay(@PathVariable UUID id, @Valid @RequestBody PaymentRequest request,
                                                          @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("PAYMENT_RECEIVED", "Payment recorded", payments.pay(id, request, key)));
    }

    @PostMapping("/payments/{paymentId}/reverse")
    @PreAuthorize("hasAuthority('billing.payment.reverse')")
    public ApiResponse<InvoiceDetail> reverse(@PathVariable UUID paymentId, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("PAYMENT_REVERSED", "Payment reversed", payments.reversePayment(paymentId, request.reason()));
    }

    @PostMapping("/invoices/{id}/refunds")
    @PreAuthorize("hasAuthority('billing.refund.initiate')")
    public ResponseEntity<ApiResponse<RefundResponse>> requestRefund(@PathVariable UUID id, @Valid @RequestBody RefundRequest request,
                                                                     @RequestHeader(value = "Idempotency-Key", required = false) String refundKey) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("REFUND_REQUESTED", "Refund requested", payments.requestRefund(id, request, refundKey)));
    }

    @GetMapping("/refunds")
    @Operation(summary = "Refund requests (filter by status or invoice)")
    @PreAuthorize("hasAnyAuthority('billing.read', 'billing.refund.approve')")
    public ApiResponse<PageResponse<RefundResponse>> refunds(@RequestParam(required = false) RefundStatus status,
                                                             @RequestParam(required = false) UUID invoiceId,
                                                             @RequestParam(defaultValue = "0") int page,
                                                             @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(payments.refunds(status, invoiceId, page, size));
    }

    @PostMapping("/refunds/{refundId}/approve")
    @PreAuthorize("hasAuthority('billing.refund.approve')")
    public ApiResponse<RefundResponse> approve(@PathVariable UUID refundId) {
        return ApiResponse.ok("REFUND_APPROVED", "Refund approved", payments.approveRefund(refundId));
    }

    @PostMapping("/refunds/{refundId}/reject")
    @PreAuthorize("hasAuthority('billing.refund.approve')")
    public ApiResponse<RefundResponse> reject(@PathVariable UUID refundId, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("REFUND_REJECTED", "Refund rejected", payments.rejectRefund(refundId, request.reason()));
    }

    @PostMapping("/refunds/{refundId}/paid")
    @PreAuthorize("hasAuthority('billing.refund.approve')")
    public ApiResponse<RefundResponse> paid(@PathVariable UUID refundId, @Valid @RequestBody RefundPaidRequest request) {
        return ApiResponse.ok("REFUND_PAID", "Refund paid out", payments.markRefundPaid(refundId, request.transactionReference()));
    }

    // ------------------------------------------------------------------ deposits, claims, ledger

    @PostMapping("/deposits")
    @PreAuthorize("hasAuthority('billing.payment.collect')")
    public ResponseEntity<ApiResponse<DepositResponse>> deposit(@Valid @RequestBody DepositRequest request,
                                                                @RequestHeader(value = "Idempotency-Key", required = false) String depositKey) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("DEPOSIT_RECEIVED", "Advance deposit received", payments.collectDeposit(request, depositKey)));
    }

    @GetMapping("/deposits")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<DepositResponse>> deposits(@RequestParam(required = false) UUID patientId,
                                                               @RequestParam(required = false) UUID admissionId,
                                                               @RequestParam(defaultValue = "0") int page,
                                                               @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(payments.deposits(patientId, admissionId, page, size));
    }

    @PostMapping("/claims")
    @PreAuthorize("hasAuthority('billing.claim.manage')")
    public ResponseEntity<ApiResponse<InsuranceClaimResponse>> claim(@Valid @RequestBody ClaimRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("CLAIM_CREATED", "Insurance claim created", payments.createClaim(request)));
    }

    @PostMapping("/claims/{claimId}/transition")
    @PreAuthorize("hasAuthority('billing.claim.manage')")
    public ApiResponse<InsuranceClaimResponse> transition(@PathVariable UUID claimId, @Valid @RequestBody ClaimTransitionRequest request) {
        return ApiResponse.ok("CLAIM_UPDATED", "Claim updated", payments.transitionClaim(claimId, request));
    }

    @GetMapping("/claims")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<InsuranceClaimResponse>> claims(@RequestParam(required = false) ClaimStatus status,
                                                                    @RequestParam(required = false) UUID patientId,
                                                                    @RequestParam(defaultValue = "0") int page,
                                                                    @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(payments.claims(status, patientId, page, size));
    }

    @GetMapping("/ledger")
    @PreAuthorize("hasAnyAuthority('billing.read', 'finance.read')")
    public ApiResponse<PageResponse<LedgerEntryResponse>> ledger(@RequestParam UUID patientId,
                                                                 @RequestParam(defaultValue = "0") int page,
                                                                 @RequestParam(defaultValue = "100") int size) {
        return ApiResponse.ok(payments.ledger(patientId, page, size));
    }

    // ------------------------------------------------------------------ internal

    @PostMapping("/internal/charges")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<ChargeResponse> charge(@RequestBody ChargeRequest request,
                                              @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.ok("CHARGE_ACCEPTED", "Charge accepted", intake.accept(request, key));
    }

    @PostMapping("/internal/charges/cancellations")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> cancelCharge(@RequestBody ChargeCancellation request) {
        intake.cancel(request);
        return ApiResponse.ok("CHARGE_CANCELLED", "Charge cancellation accepted", null);
    }

    @PostMapping("/internal/charges/encounter-links")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Integer> linkChargesToEncounter(
            @RequestBody com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeEncounterLink request) {
        return ApiResponse.ok("CHARGES_LINKED", "Charges linked to the encounter", intake.linkEncounter(request));
    }

        @GetMapping("/internal/admissions/{admissionId}/balance")
    @PreAuthorize("hasAnyAuthority('internal.service', 'billing.read')")
    public ApiResponse<AdmissionBalance> admissionBalance(@PathVariable UUID admissionId) {
        return ApiResponse.ok(invoices.admissionBalance(admissionId));
    }
}
