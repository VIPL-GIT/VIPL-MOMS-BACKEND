package com.tattvamedha.moms.billing.controller;

import com.tattvamedha.moms.billing.dto.BillingDtos.CreditNoteView;
import com.tattvamedha.moms.billing.dto.BillingDtos.InvoiceDetail;
import com.tattvamedha.moms.billing.dto.BillingDtos.ReasonRequest;
import com.tattvamedha.moms.billing.dto.response.ChargeResponse;
import com.tattvamedha.moms.billing.dto.response.RefundResponse;
import com.tattvamedha.moms.billing.service.AccountService;
import com.tattvamedha.moms.billing.service.AccountService.AccountRow;
import com.tattvamedha.moms.billing.service.AccountService.PayerRequest;
import com.tattvamedha.moms.billing.service.AccountStatementService;
import com.tattvamedha.moms.billing.service.AccountStatementService.Statement;
import com.tattvamedha.moms.billing.service.BillingPolicyService;
import com.tattvamedha.moms.billing.service.BillingPolicyService.PolicyRequest;
import com.tattvamedha.moms.billing.service.BillingPolicyService.PolicyView;
import com.tattvamedha.moms.billing.service.BillingReportService;
import com.tattvamedha.moms.billing.service.ChargeIntakeService;
import com.tattvamedha.moms.billing.service.ChargeIntakeService.ManualChargeRequest;
import com.tattvamedha.moms.billing.service.ChargeIntakeService.ReverseRequest;
import com.tattvamedha.moms.billing.service.FinancialDocumentService;
import com.tattvamedha.moms.billing.service.InvoiceService;
import com.tattvamedha.moms.billing.service.PaymentService;
import com.tattvamedha.moms.billing.service.PaymentService.DepositRefundRequest;
import com.tattvamedha.moms.billing.service.TaxRuleService;
import com.tattvamedha.moms.billing.service.TaxRuleService.TaxRuleRequest;
import com.tattvamedha.moms.billing.service.TaxRuleService.TaxRuleView;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.outbox.ChargePublisher.AdmissionAccount;
import com.tattvamedha.moms.common.outbox.ChargePublisher.ChargeConfirmation;
import com.tattvamedha.moms.common.security.ScopeResolver;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Phase 24: billing accounts, settlement, discounts approval, credit notes, policy, tax rules, reports and documents. */
@RestController
@RequestMapping("/api/v1/billing")
@RequiredArgsConstructor
public class RevenueCycleController {

    static final String READ = "hasAnyAuthority('billing.read', 'billing.invoice.create', 'billing.payment.collect')";

    private final AccountService accounts;
    private final AccountStatementService statements;
    private final ChargeIntakeService intake;
    private final InvoiceService invoices;
    private final PaymentService payments;
    private final BillingPolicyService policies;
    private final TaxRuleService taxRules;
    private final BillingReportService reports;
    private final FinancialDocumentService documents;
    private final ScopeResolver scopes;

    // ------------------------------------------------------------------ accounts

    @GetMapping("/accounts")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<AccountRow>> accounts(@RequestParam(required = false) String type,
                                                          @RequestParam(required = false) String status,
                                                          @RequestParam(required = false) UUID patientId,
                                                          @RequestParam(required = false) String q,
                                                          @RequestParam(defaultValue = "false") boolean outstanding,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(accounts.list(type, status, patientId, q, outstanding, page, size));
    }

    /** The account of an admission or an encounter (admission / encounter screens link here). */
    @GetMapping("/accounts/for-visit")
    @PreAuthorize(READ)
    public ApiResponse<AccountRow> forVisit(@RequestParam(required = false) UUID admissionId, @RequestParam(required = false) UUID encounterId) {
        return ApiResponse.ok(accounts.row(accounts.forVisit(admissionId, encounterId)));
    }

    @GetMapping("/accounts/{id}/statement")
    @PreAuthorize(READ)
    public ApiResponse<Statement> statement(@PathVariable UUID id, @RequestParam(defaultValue = "true") boolean refresh) {
        return ApiResponse.ok(statements.statement(id, refresh));
    }

    @PutMapping("/accounts/{id}/payer")
    @PreAuthorize("hasAuthority('billing.payer.manage')")
    public ApiResponse<Statement> payer(@PathVariable UUID id, @Valid @RequestBody PayerRequest request) {
        accounts.updatePayer(id, request);
        return ApiResponse.ok("PAYER_UPDATED", "Payer details saved", statements.statement(id, false));
    }

    @PostMapping("/accounts/{id}/charges")
    @PreAuthorize("hasAuthority('billing.charge.manual')")
    public ApiResponse<ChargeResponse> manualCharge(@PathVariable UUID id, @Valid @RequestBody ManualChargeRequest request,
                                                    @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.ok("CHARGE_POSTED", "Charge added", intake.manual(id, request, key));
    }

    @PostMapping("/charges/{chargeId}/reverse")
    @PreAuthorize("hasAuthority('billing.charge.reverse')")
    public ApiResponse<ChargeResponse> reverseCharge(@PathVariable UUID chargeId, @Valid @RequestBody ReverseRequest request) {
        return ApiResponse.ok("CHARGE_REVERSED", "Charge reversed", intake.reverse(chargeId, request));
    }

    @PostMapping("/accounts/{id}/credit-notes")
    @PreAuthorize("hasAuthority('billing.creditnote.issue')")
    public ApiResponse<List<CreditNoteView>> creditNotes(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("CREDIT_NOTE_ISSUED", "Credit note issued", statements.issueCreditNotes(id, request.reason()));
    }

    @PostMapping("/accounts/{id}/finalize-room-charges")
    @PreAuthorize("hasAuthority('billing.settlement.manage')")
    public ApiResponse<Statement> finalizeRoom(@PathVariable UUID id) {
        return ApiResponse.ok("ROOM_CHARGES_FINALISED", "Room charges finalised", statements.finalizeRoomCharges(id));
    }

    @PostMapping("/accounts/{id}/apply-deposits")
    @PreAuthorize("hasAuthority('billing.payment.collect')")
    public ApiResponse<Statement> applyDeposits(@PathVariable UUID id, @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.ok("DEPOSITS_APPLIED", "Deposit applied to the bill", statements.applyDeposits(id, key));
    }

    public record SettleRequest(@Size(max = 1000) String note) {
    }

    @PostMapping("/accounts/{id}/settle")
    @PreAuthorize("hasAuthority('billing.settlement.manage')")
    public ApiResponse<Statement> settle(@PathVariable UUID id, @Valid @RequestBody(required = false) SettleRequest request) {
        return ApiResponse.ok("ACCOUNT_SETTLED", "Account settled", statements.settle(id, request == null ? null : request.note()));
    }

    @PostMapping("/accounts/{id}/reopen")
    @PreAuthorize("hasAuthority('billing.settlement.manage')")
    public ApiResponse<Statement> reopen(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("ACCOUNT_REOPENED", "Account reopened", statements.reopen(id, request.reason()));
    }

    // ------------------------------------------------------------------ discounts, payer, deposits, reconciliation

    @PostMapping("/invoices/{id}/discount/approve")
    @PreAuthorize("hasAuthority('billing.discount.approve')")
    public ApiResponse<InvoiceDetail> approveDiscount(@PathVariable UUID id) {
        return ApiResponse.ok("DISCOUNT_APPROVED", "Discount approved", invoices.approveDiscount(id));
    }

    @PostMapping("/invoices/{id}/discount/reject")
    @PreAuthorize("hasAuthority('billing.discount.approve')")
    public ApiResponse<InvoiceDetail> rejectDiscount(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("DISCOUNT_REJECTED", "Discount rejected", invoices.rejectDiscount(id, request.reason()));
    }

    public record ShortfallRequest(@NotNull @DecimalMin("0.01") @Digits(integer = 12, fraction = 2) BigDecimal amount,
                                   @NotBlank @Size(max = 500) String reason) {
    }

    @PostMapping("/invoices/{id}/payer-shortfall")
    @PreAuthorize("hasAuthority('billing.payer.manage')")
    public ApiResponse<InvoiceDetail> shortfall(@PathVariable UUID id, @Valid @RequestBody ShortfallRequest request) {
        return ApiResponse.ok("PAYER_SHORTFALL_MOVED", "Moved to the patient's share", payments.transferPayerShortfall(id, request.amount(), request.reason()));
    }

    @PostMapping("/deposits/{id}/refunds")
    @PreAuthorize("hasAuthority('billing.refund.initiate')")
    public ApiResponse<RefundResponse> depositRefund(@PathVariable UUID id, @Valid @RequestBody DepositRefundRequest request,
                                                     @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.ok("REFUND_REQUESTED", "Deposit refund requested", payments.requestDepositRefund(id, request, key));
    }

    public record ReconcileRequest(@NotNull @Pattern(regexp = "RECONCILED|DISPUTED") String status, @NotBlank @Size(max = 500) String note) {
    }

    @PostMapping("/payments/{id}/reconcile")
    @PreAuthorize("hasAuthority('billing.payment.reconcile')")
    public ApiResponse<Map<String, Object>> reconcilePayment(@PathVariable UUID id, @Valid @RequestBody ReconcileRequest request) {
        return ApiResponse.ok("PAYMENT_RECONCILED", "Reconciliation recorded", payments.reconcile("payment", id, request.status(), request.note()));
    }

    @PostMapping("/deposits/{id}/reconcile")
    @PreAuthorize("hasAuthority('billing.payment.reconcile')")
    public ApiResponse<Map<String, Object>> reconcileDeposit(@PathVariable UUID id, @Valid @RequestBody ReconcileRequest request) {
        return ApiResponse.ok("DEPOSIT_RECONCILED", "Reconciliation recorded", payments.reconcile("deposit", id, request.status(), request.note()));
    }

    // ------------------------------------------------------------------ policy and tax rules

    @GetMapping("/policy")
    @PreAuthorize(READ)
    public ApiResponse<PolicyView> policy() {
        return ApiResponse.ok(policies.get());
    }

    @PutMapping("/policy")
    @PreAuthorize("hasAuthority('billing.policy.manage')")
    public ApiResponse<PolicyView> updatePolicy(@Valid @RequestBody PolicyRequest request) {
        return ApiResponse.ok("BILLING_POLICY_SAVED", "Billing policy saved", policies.update(request));
    }

    @GetMapping("/policy/history")
    @PreAuthorize("hasAnyAuthority('billing.policy.manage', 'billing.report.read')")
    public ApiResponse<List<Map<String, Object>>> policyHistory() {
        return ApiResponse.ok(policies.history());
    }

    @GetMapping("/tax-rules")
    @PreAuthorize(READ)
    public ApiResponse<List<TaxRuleView>> taxRules() {
        return ApiResponse.ok(taxRules.list());
    }

    @PostMapping("/tax-rules")
    @PreAuthorize("hasAuthority('billing.policy.manage')")
    public ApiResponse<TaxRuleView> createTaxRule(@Valid @RequestBody TaxRuleRequest request) {
        return ApiResponse.ok("TAX_RULE_CREATED", "Tax rule added", taxRules.create(request));
    }

    @PostMapping("/tax-rules/{id}/deactivate")
    @PreAuthorize("hasAuthority('billing.policy.manage')")
    public ApiResponse<TaxRuleView> deactivateTaxRule(@PathVariable UUID id) {
        return ApiResponse.ok("TAX_RULE_DEACTIVATED", "Tax rule switched off", taxRules.deactivate(id));
    }

    // ------------------------------------------------------------------ reports

    @GetMapping("/reports/summary")
    @PreAuthorize("hasAuthority('billing.report.read')")
    public ApiResponse<Map<String, Object>> summary(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(reports.summary(from, to));
    }

    @GetMapping("/reports/{name}")
    @PreAuthorize("hasAuthority('billing.report.read')")
    public ResponseEntity<?> report(@PathVariable String name,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                    @RequestParam(defaultValue = "json") String format) {
        List<Map<String, Object>> rows = switch (name) {
            case "collections" -> reports.collections(from, to);
            case "outstanding" -> reports.outstanding();
            case "service-activity" -> reports.serviceActivity(from, to);
            default -> throw new com.tattvamedha.moms.common.exception.ResourceNotFoundException("REPORT_NOT_FOUND", "Unknown report.");
        };
        if ("csv".equalsIgnoreCase(format)) {
            byte[] body = BillingReportService.csv(rows).getBytes(StandardCharsets.UTF_8);
            return ResponseEntity.ok().contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                    .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name + ".csv").build().toString())
                    .body(body);
        }
        return ResponseEntity.ok(ApiResponse.ok(rows));
    }

    // ------------------------------------------------------------------ documents

    @GetMapping("/invoices/{id}/pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> invoicePdf(@PathVariable UUID id) {
        return pdf(documents.invoice(scopes.hospitalScope(), id));
    }

    @GetMapping("/payments/{id}/receipt.pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> receiptPdf(@PathVariable UUID id) {
        return pdf(documents.receipt(scopes.hospitalScope(), id));
    }

    @GetMapping("/deposits/{id}/receipt.pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> depositPdf(@PathVariable UUID id) {
        return pdf(documents.depositReceipt(scopes.hospitalScope(), id));
    }

    @GetMapping("/credit-notes/{id}/pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> creditNotePdf(@PathVariable UUID id) {
        return pdf(documents.creditNote(scopes.hospitalScope(), id));
    }

    @GetMapping("/accounts/{id}/statement.pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> statementPdf(@PathVariable UUID id) {
        return pdf(documents.interimStatement(scopes.hospitalScope(), id));
    }

    @GetMapping("/accounts/{id}/final-bill.pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> finalBillPdf(@PathVariable UUID id) {
        return pdf(documents.finalBill(scopes.hospitalScope(), id));
    }

    @GetMapping("/accounts/{id}/documents")
    @PreAuthorize(READ)
    public ApiResponse<List<Map<String, Object>>> accountDocuments(@PathVariable UUID id) {
        return ApiResponse.ok(documents.listForAccount(scopes.hospitalScope(), id));
    }

    static ResponseEntity<byte[]> pdf(FinancialDocumentService.Document d) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(d.fileName()).build().toString())
                .header("X-Document-SHA256", d.sha256())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(d.content());
    }

    // ------------------------------------------------------------------ internal (service tokens)

    @PostMapping("/internal/charges/confirmations")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Integer> confirm(@RequestBody ChargeConfirmation request) {
        return ApiResponse.ok("CHARGE_CONFIRMED", "Service confirmed", intake.confirm(request));
    }

    @PostMapping("/internal/accounts/admissions")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<UUID> openAdmission(@RequestBody AdmissionAccount request) {
        return ApiResponse.ok("ACCOUNT_OPENED", "Account opened", accounts.openAdmission(request).getId());
    }
}
