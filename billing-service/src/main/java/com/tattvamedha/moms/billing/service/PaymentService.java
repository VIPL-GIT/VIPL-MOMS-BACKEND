package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.dto.BillingDtos.ClaimRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.ClaimTransitionRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.DepositRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.InvoiceDetail;
import com.tattvamedha.moms.billing.dto.BillingDtos.PaymentRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.RefundRequest;
import com.tattvamedha.moms.billing.dto.response.DepositResponse;
import com.tattvamedha.moms.billing.dto.response.InsuranceClaimResponse;
import com.tattvamedha.moms.billing.dto.response.LedgerEntryResponse;
import com.tattvamedha.moms.billing.dto.response.RefundResponse;
import com.tattvamedha.moms.billing.entity.Deposit;
import com.tattvamedha.moms.billing.entity.InsuranceClaim;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.LedgerEntry;
import com.tattvamedha.moms.billing.entity.Payment;
import com.tattvamedha.moms.billing.entity.Refund;
import com.tattvamedha.moms.billing.entity.enums.ClaimStatus;
import com.tattvamedha.moms.billing.entity.enums.DepositStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.entity.enums.LedgerEntryType;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
import com.tattvamedha.moms.billing.entity.enums.PaymentStatus;
import com.tattvamedha.moms.billing.entity.enums.RefundStatus;
import com.tattvamedha.moms.billing.mapper.DepositMapper;
import com.tattvamedha.moms.billing.mapper.InsuranceClaimMapper;
import com.tattvamedha.moms.billing.mapper.LedgerEntryMapper;
import com.tattvamedha.moms.billing.mapper.RefundMapper;
import com.tattvamedha.moms.billing.repository.DepositRepository;
import com.tattvamedha.moms.billing.repository.InsuranceClaimRepository;
import com.tattvamedha.moms.billing.repository.LedgerEntryRepository;
import com.tattvamedha.moms.billing.repository.PaymentRepository;
import com.tattvamedha.moms.billing.repository.RefundRepository;
import com.tattvamedha.moms.billing.approval.BillingApprovalChecks;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.DuplicateResourceException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.outbox.NotificationPublisher;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Payments, refunds, advance deposits and insurance claims (Flow I). */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final InvoiceService invoices;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final DepositRepository deposits;
    private final InsuranceClaimRepository claims;
    private final LedgerEntryRepository ledgerEntries;
    private final RefundMapper refundMapper;
    private final DepositMapper depositMapper;
    private final InsuranceClaimMapper claimMapper;
    private final LedgerEntryMapper ledgerMapper;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final LedgerWriter ledger;
    private final NotificationPublisher notifications;
    private final AccountService accounts;
    private final AccountEvents events;
    private final BillingApprovalChecks approvalChecks;

    static final java.util.Set<PaymentMode> NEEDS_RECONCILIATION = java.util.EnumSet.of(PaymentMode.CARD, PaymentMode.UPI,
            PaymentMode.NET_BANKING, PaymentMode.CHEQUE);

    // ------------------------------------------------------------------ payments

    @Transactional
    public InvoiceDetail pay(UUID invoiceId, PaymentRequest r, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw new BusinessRuleException("IDEMPOTENCY_KEY_REQUIRED", "Payments must include an Idempotency-Key header.");
        }
        var replay = payments.findByTenantIdAndHospitalIdAndIdempotencyKey(scope.tenantId(), scope.hospitalId(), idempotencyKey);
        if (replay.isPresent()) {
            if (!replay.get().getInvoice().getId().equals(invoiceId)) {
                throw new DuplicateResourceException("IDEMPOTENCY_KEY_REUSED", "This payment reference was already used for another invoice.");
            }
            return invoices.get(invoiceId); // safe retry: the original payment stands
        }
        Invoice inv = invoices.lock(scope, invoiceId);
        // A concurrent submission with the same key may have committed while this one waited for the invoice lock:
        // answer it as the retry it is instead of failing on the unique key (the payment was made).
        var committed = payments.findByTenantIdAndHospitalIdAndIdempotencyKey(scope.tenantId(), scope.hospitalId(), idempotencyKey);
        if (committed.isPresent()) {
            if (!committed.get().getInvoice().getId().equals(invoiceId)) {
                throw new DuplicateResourceException("IDEMPOTENCY_KEY_REUSED", "This payment reference was already used for another invoice.");
            }
            log.info("Duplicate payment submission answered with the original invoiceId={} receipt={}", invoiceId,
                    committed.get().getReceiptNumber());
            return invoices.detail(inv);
        }
        if (inv.getStatus() == InvoiceStatus.DRAFT) {
            throw new InvalidStateTransitionException("INVOICE_NOT_ISSUED", "Issue the invoice before collecting payment.");
        }
        if (inv.getStatus() == InvoiceStatus.CANCELLED) {
            throw new InvalidStateTransitionException("INVOICE_CANCELLED", "This invoice has been cancelled.");
        }
        if (inv.getStatus() == InvoiceStatus.PAID || inv.getBalanceDue().signum() <= 0) {
            throw new BusinessRuleException("INVOICE_ALREADY_PAID", "This invoice has already been paid.");
        }
        if (r.amount().compareTo(inv.getBalanceDue()) > 0) {
            throw new BusinessRuleException("PAYMENT_EXCEEDS_BALANCE",
                    "Payment exceeds the balance due (" + inv.getBalanceDue().toPlainString() + ").");
        }
        Deposit deposit = null;
        if (r.paymentMode() == PaymentMode.DEPOSIT) {
            if (r.depositId() == null) {
                throw new BusinessRuleException("DEPOSIT_REQUIRED", "Select the advance deposit to apply.");
            }
            deposit = deposits.lockById(r.depositId(), scope.tenantId(), scope.hospitalId())
                    .filter(d -> d.getPatientId().equals(inv.getPatientId()))
                    .filter(d -> d.getAccountId() == null || inv.getAccountId() == null || d.getAccountId().equals(inv.getAccountId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Advance deposit"));
            if (deposit.getStatus() != DepositStatus.ACTIVE || deposit.getBalance().compareTo(r.amount()) < 0) {
                throw new BusinessRuleException("DEPOSIT_INSUFFICIENT", "The deposit balance is insufficient.");
            }
            deposit.setBalance(deposit.getBalance().subtract(r.amount()));
            if (deposit.getBalance().signum() == 0) {
                deposit.setStatus(DepositStatus.EXHAUSTED);
            }
        }
        Payment p = new Payment();
        p.setTenantId(scope.tenantId());
        p.setHospitalId(scope.hospitalId());
        p.setReceiptNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "RCPT"));
        p.setInvoice(inv);
        p.setPatientId(inv.getPatientId());
        p.setAmount(r.amount());
        p.setPaymentMode(r.paymentMode());
        p.setTransactionReference(r.transactionReference());
        p.setDeposit(deposit);
        p.setReceivedAt(Instant.now());
        p.setReceivedBy(scope.actor().userId());
        p.setStatus(PaymentStatus.COMPLETED);
        p.setIdempotencyKey(idempotencyKey);
        p.setAccountId(inv.getAccountId());
        p.setReconciliationStatus(NEEDS_RECONCILIATION.contains(r.paymentMode()) ? "PENDING" : "NOT_REQUIRED");
        payments.saveAndFlush(p);
        inv.setPaidAmount(inv.getPaidAmount().add(r.amount()));
        invoices.recompute(inv);
        inv.setStatus(inv.getBalanceDue().signum() == 0 ? InvoiceStatus.PAID : InvoiceStatus.PARTIALLY_PAID);
        if (deposit == null) { // deposit money was already credited when it was received
            ledger.credit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.PAYMENT, inv.getPatientId(), inv.getId(),
                    "PAYMENT", p.getId(), r.amount(), r.paymentMode() + " " + p.getReceiptNumber());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "PAYMENT_RECEIVED", "Payment",
                p.getId(), inv.getPatientId(), r.amount() + " " + r.paymentMode());
        events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), deposit == null ? "PAYMENT_RECEIVED" : "DEPOSIT_APPLIED",
                p.getReceiptNumber() + " " + r.paymentMode() + (deposit == null ? "" : " from " + deposit.getDepositNumber()) + " on " + inv.getInvoiceNumber(),
                r.amount(), "Payment", p.getId());
        log.info("Payment received invoiceId={} receipt={} amount={} mode={}", inv.getId(), p.getReceiptNumber(), r.amount(), r.paymentMode());
        return invoices.detail(inv);
    }

    @Transactional
    public InvoiceDetail reversePayment(UUID paymentId, String reason) {
        Scope scope = scopes.hospitalScope();
        Payment p = payments.findByIdAndTenantIdAndHospitalId(paymentId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment"));
        if (p.getStatus() != PaymentStatus.COMPLETED) {
            throw new InvalidStateTransitionException("This payment has already been reversed.");
        }
        if (!refunds.findByPayment_Id(p.getId()).stream().filter(x -> x.getStatus() != RefundStatus.REJECTED).toList().isEmpty()) {
            throw new BusinessRuleException("PAYMENT_HAS_REFUNDS", "A payment with refunds cannot be reversed.");
        }
        Invoice inv = invoices.lock(scope, p.getInvoice().getId());
        p.setStatus(PaymentStatus.REVERSED);
        p.setReversalReason(reason);
        inv.setPaidAmount(inv.getPaidAmount().subtract(p.getAmount()));
        invoices.recompute(inv);
        inv.setStatus(inv.getPaidAmount().signum() == 0 ? InvoiceStatus.ISSUED : InvoiceStatus.PARTIALLY_PAID);
        if (p.getDeposit() != null) {
            Deposit d = deposits.lockById(p.getDeposit().getId(), scope.tenantId(), scope.hospitalId()).orElseThrow();
            d.setBalance(d.getBalance().add(p.getAmount()));
            d.setStatus(DepositStatus.ACTIVE);
        } else {
            ledger.debit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.PAYMENT_REVERSAL, inv.getPatientId(), inv.getId(),
                    "PAYMENT", p.getId(), p.getAmount(), "Reversal of " + p.getReceiptNumber() + ": " + reason);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "PAYMENT_REVERSED", "Payment",
                p.getId(), inv.getPatientId(), reason);
        events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "PAYMENT_REVERSED",
                p.getReceiptNumber() + ": " + reason, p.getAmount(), "Payment", p.getId());
        return invoices.detail(inv);
    }

    // ------------------------------------------------------------------ refunds

    @Transactional
    public RefundResponse requestRefund(UUID invoiceId, RefundRequest r) {
        return requestRefund(invoiceId, r, null);
    }

    @Transactional
    public RefundResponse requestRefund(UUID invoiceId, RefundRequest r, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        var replay = replayRefund(scope, idempotencyKey);
        if (replay != null) {
            return replay;
        }
        Invoice inv = invoices.lock(scope, invoiceId);
        Payment p = payments.findByIdAndTenantIdAndHospitalId(r.paymentId(), scope.tenantId(), scope.hospitalId())
                .filter(x -> x.getInvoice().getId().equals(invoiceId))
                .orElseThrow(() -> new ResourceNotFoundException("Payment"));
        if (p.getStatus() != PaymentStatus.COMPLETED) {
            throw new BusinessRuleException("PAYMENT_NOT_REFUNDABLE", "Only a completed payment can be refunded.");
        }
        BigDecimal alreadyRefunded = refunds.findByPayment_Id(p.getId()).stream()
                .filter(x -> x.getStatus() != RefundStatus.REJECTED).map(Refund::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (alreadyRefunded.add(r.amount()).compareTo(p.getAmount()) > 0) {
            throw new BusinessRuleException("REFUND_EXCEEDS_PAYMENT",
                    "Refund exceeds the refundable amount (" + p.getAmount().subtract(alreadyRefunded).toPlainString() + ").");
        }
        Refund f = new Refund();
        f.setTenantId(scope.tenantId());
        f.setHospitalId(scope.hospitalId());
        f.setRefundNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "RFD"));
        f.setInvoice(inv);
        f.setPayment(p);
        f.setAmount(r.amount());
        f.setReason(r.reason());
        f.setRefundMode(r.refundMode());
        f.setStatus(RefundStatus.REQUESTED);
        f.setRequestedBy(scope.actor().userId());
        f.setAccountId(inv.getAccountId());
        f.setPatientId(inv.getPatientId());
        f.setIdempotencyKey(blankToNull(idempotencyKey));
        refunds.save(f);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "REFUND_REQUESTED", "Refund",
                f.getId(), inv.getPatientId(), r.amount() + ": " + r.reason());
        events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "REFUND_REQUESTED",
                f.getRefundNumber() + " against " + p.getReceiptNumber() + ": " + r.reason(), r.amount(), "Refund", f.getId());
        return refundMapper.toResponse(f);
    }

    @Transactional
    public RefundResponse approveRefund(UUID refundId) {
        Scope scope = scopes.hospitalScope();
        Refund f = refund(scope, refundId);
        if (f.getStatus() != RefundStatus.REQUESTED) {
            throw new InvalidStateTransitionException("Only a requested refund can be approved.");
        }
        boolean samePerson = Objects.equals(f.getRequestedBy(), scope.actor().userId());
        if (samePerson && approvalChecks.secondPersonRequired(BillingApprovalChecks.REFUND, scope.tenantId(), scope.hospitalId())) {
            throw new ScopeViolationException("SELF_APPROVAL_NOT_ALLOWED", "A refund must be approved by someone other than the requester.");
        }
        f.setStatus(RefundStatus.APPROVED);
        f.setApprovedBy(scope.actor().userId());
        f.setApprovedAt(Instant.now());
        events.record(scope.tenantId(), scope.hospitalId(), f.getAccountId(), "REFUND_APPROVED", f.getRefundNumber(), f.getAmount(), "Refund", f.getId());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "REFUND_APPROVED", "Refund",
                f.getId(), patientOf(f), samePerson ? "Requested and approved by the same person (hospital allows one-person approval)." : null);
        return refundMapper.toResponse(f);
    }

    @Transactional
    public RefundResponse rejectRefund(UUID refundId, String reason) {
        Scope scope = scopes.hospitalScope();
        Refund f = refund(scope, refundId);
        if (f.getStatus() != RefundStatus.REQUESTED) {
            throw new InvalidStateTransitionException("Only a requested refund can be rejected.");
        }
        f.setStatus(RefundStatus.REJECTED);
        f.setRejectionReason(reason);
        events.record(scope.tenantId(), scope.hospitalId(), f.getAccountId(), "REFUND_REJECTED", f.getRefundNumber() + ": " + reason, f.getAmount(), "Refund", f.getId());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "REFUND_REJECTED", "Refund",
                f.getId(), patientOf(f), reason);
        return refundMapper.toResponse(f);
    }

    @Transactional
    public RefundResponse markRefundPaid(UUID refundId, String transactionReference) {
        Scope scope = scopes.hospitalScope();
        Refund f = refund(scope, refundId);
        if (f.getStatus() != RefundStatus.APPROVED) {
            throw new InvalidStateTransitionException("Only an approved refund can be paid out.");
        }
        if (f.getDeposit() != null) {
            Deposit d = deposits.lockById(f.getDeposit().getId(), scope.tenantId(), scope.hospitalId()).orElseThrow();
            if (d.getBalance().compareTo(f.getAmount()) < 0) {
                throw new BusinessRuleException("REFUND_EXCEEDS_DEPOSIT", "The deposit balance (" + d.getBalance().toPlainString()
                        + ") is now less than this refund; it was used against a bill after the refund was approved.");
            }
            d.setBalance(d.getBalance().subtract(f.getAmount()));
            d.setRefundedAmount(d.getRefundedAmount().add(f.getAmount()));
            if (d.getBalance().signum() == 0) {
                d.setStatus(d.getRefundedAmount().compareTo(d.getAmount()) == 0 ? DepositStatus.REFUNDED : DepositStatus.EXHAUSTED);
            }
            f.setStatus(RefundStatus.PAID);
            f.setPaidAt(Instant.now());
            f.setTransactionReference(transactionReference);
            ledger.debit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.DEPOSIT_REFUNDED, d.getPatientId(), null,
                    "REFUND", f.getId(), f.getAmount(), "Deposit refund " + f.getRefundNumber() + " of " + d.getDepositNumber());
            audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "DEPOSIT_REFUND_PAID", "Refund",
                    f.getId(), d.getPatientId(), f.getAmount().toPlainString());
            events.record(scope.tenantId(), scope.hospitalId(), f.getAccountId(), "DEPOSIT_REFUNDED",
                    f.getRefundNumber() + " of " + d.getDepositNumber(), f.getAmount(), "Refund", f.getId());
            return refundMapper.toResponse(f);
        }
        Invoice inv = invoices.lock(scope, f.getInvoice().getId());
        f.setStatus(RefundStatus.PAID);
        f.setPaidAt(Instant.now());
        f.setTransactionReference(transactionReference);
        inv.setRefundedAmount(inv.getRefundedAmount().add(f.getAmount()));
        invoices.recompute(inv);
        if (inv.getBalanceDue().signum() > 0 && inv.getStatus() == InvoiceStatus.PAID) {
            inv.setStatus(InvoiceStatus.PARTIALLY_PAID);
        }
        ledger.debit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.REFUND, inv.getPatientId(), inv.getId(),
                "REFUND", f.getId(), f.getAmount(), "Refund " + f.getRefundNumber());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "REFUND_PAID", "Refund",
                f.getId(), inv.getPatientId(), f.getAmount().toPlainString());
        events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "REFUND_PAID", f.getRefundNumber(), f.getAmount(), "Refund", f.getId());
        return refundMapper.toResponse(f);
    }

    private static UUID patientOf(Refund f) {
        return f.getPatientId() != null ? f.getPatientId() : f.getInvoice() != null ? f.getInvoice().getPatientId()
                : f.getDeposit() != null ? f.getDeposit().getPatientId() : null;
    }

    private RefundResponse replayRefund(Scope scope, String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        if (key.length() > 100) {
            throw new BusinessRuleException("IDEMPOTENCY_KEY_INVALID", "The request reference is too long.");
        }
        return refunds.findByTenantIdAndHospitalIdAndIdempotencyKey(scope.tenantId(), scope.hospitalId(), key)
                .map(refundMapper::toResponse).orElse(null);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private Refund refund(Scope scope, UUID id) {
        return refunds.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Refund"));
    }

    // ------------------------------------------------------------------ deposits

    @Transactional
    public DepositResponse collectDeposit(DepositRequest r) {
        return collectDeposit(r, null);
    }

    /**
     * An advance. With an admission it is held on the admission's account (opened if needed). The Idempotency-Key makes
     * a repeated submission (double click, network retry) return the first deposit instead of collecting twice.
     */
    @Transactional
    public DepositResponse collectDeposit(DepositRequest r, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw new BusinessRuleException("IDEMPOTENCY_KEY_REQUIRED", "Deposits must include an Idempotency-Key header.");
        }
        var replay = deposits.findByTenantIdAndHospitalIdAndIdempotencyKey(scope.tenantId(), scope.hospitalId(), idempotencyKey);
        if (replay.isPresent()) {
            return depositMapper.toResponse(replay.get());
        }
        if (r.paymentMode() == PaymentMode.DEPOSIT || r.paymentMode() == PaymentMode.INSURANCE) {
            throw new BusinessRuleException("INVALID_DEPOSIT_MODE", "Advance deposits must be paid by cash, card, UPI, net banking or cheque.");
        }
        if (NEEDS_RECONCILIATION.contains(r.paymentMode()) && (r.transactionReference() == null || r.transactionReference().isBlank())) {
            throw new BusinessRuleException("TRANSACTION_REFERENCE_REQUIRED", "Enter the card / UPI / bank / cheque reference.");
        }
        UUID accountId = null;
        if (r.admissionId() != null) {
            accountId = accounts.resolve(scope.tenantId(), scope.hospitalId(), r.patientId(), r.patientName(), null, null,
                    r.admissionId(), "DEPOSIT", null, Instant.now()).getId();
        }
        Deposit d = new Deposit();
        d.setTenantId(scope.tenantId());
        d.setHospitalId(scope.hospitalId());
        d.setDepositNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "DEP"));
        d.setPatientId(r.patientId());
        d.setPatientName(r.patientName());
        d.setAdmissionId(r.admissionId());
        d.setAmount(r.amount());
        d.setBalance(r.amount());
        d.setPaymentMode(r.paymentMode());
        d.setTransactionReference(r.transactionReference());
        d.setReceivedAt(Instant.now());
        d.setStatus(DepositStatus.ACTIVE);
        d.setAccountId(accountId);
        d.setIdempotencyKey(idempotencyKey);
        d.setReceivedBy(scope.actor().userId());
        d.setReconciliationStatus(NEEDS_RECONCILIATION.contains(r.paymentMode()) ? "PENDING" : "NOT_REQUIRED");
        deposits.saveAndFlush(d);
        ledger.credit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.DEPOSIT_RECEIVED, r.patientId(), null,
                "DEPOSIT", d.getId(), r.amount(), "Advance " + d.getDepositNumber());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "DEPOSIT_RECEIVED", "Deposit",
                d.getId(), r.patientId(), r.amount().toPlainString());
        events.record(scope.tenantId(), scope.hospitalId(), accountId, "DEPOSIT_RECEIVED",
                d.getDepositNumber() + " " + r.paymentMode(), r.amount(), "Deposit", d.getId());
        return depositMapper.toResponse(d);
    }

    @Transactional(readOnly = true)
    public PageResponse<DepositResponse> deposits(UUID patientId, UUID admissionId, int page, int size) {
        return deposits(patientId, admissionId, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<DepositResponse> deposits(UUID patientId, UUID admissionId, UUID accountId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<Deposit>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId),
                Specs.eq("admissionId", admissionId), Specs.eq("accountId", accountId));
        return PageResponse.of(deposits.findAll(spec, PageRequests.of(page, size, "receivedAt,desc", Set.of("receivedAt"), "receivedAt,desc")),
                depositMapper::toResponse);
    }

    /** Refund work-queue for approvers and cashiers (scoped to the caller's hospital). */
    @Transactional(readOnly = true)
    public PageResponse<RefundResponse> refunds(RefundStatus status, UUID invoiceId, int page, int size) {
        return refunds(status, invoiceId, null, null, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<RefundResponse> refunds(RefundStatus status, UUID invoiceId, UUID depositId, UUID accountId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<Refund>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status),
                Specs.eq("invoice.id", invoiceId), Specs.eq("deposit.id", depositId), Specs.eq("accountId", accountId));
        return PageResponse.of(refunds.findAll(spec, PageRequests.of(page, size, "createdAt,desc", Set.of("createdAt"), "createdAt,desc")),
                refundMapper::toResponse);
    }

    // ------------------------------------------------------------------ insurance claims

    @Transactional
    public InsuranceClaimResponse createClaim(ClaimRequest r) {
        Scope scope = scopes.hospitalScope();
        Invoice inv = invoices.lock(scope, r.invoiceId());
        if (inv.getStatus() == InvoiceStatus.DRAFT || inv.getStatus() == InvoiceStatus.CANCELLED) {
            throw new InvalidStateTransitionException("Claims can be raised only on issued invoices.");
        }
        BigDecimal claimable = inv.getPayerAmount().signum() > 0 ? inv.getPayerAmount().subtract(inv.getPayerSettledAmount()) : inv.getTotalAmount();
        if (r.claimedAmount().compareTo(claimable) > 0) {
            throw new BusinessRuleException("CLAIM_EXCEEDS_INVOICE", inv.getPayerAmount().signum() > 0
                    ? "The claimed amount exceeds the payer's share of this invoice (" + claimable.toPlainString() + ")."
                    : "The claimed amount exceeds the invoice total.");
        }
        InsuranceClaim c = new InsuranceClaim();
        c.setTenantId(scope.tenantId());
        c.setHospitalId(scope.hospitalId());
        c.setClaimNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "CLM"));
        c.setInvoice(inv);
        c.setPatientId(inv.getPatientId());
        c.setInsurerName(r.insurerName());
        c.setTpaName(r.tpaName());
        c.setPolicyNumber(r.policyNumber());
        c.setPreAuthorizationNumber(r.preAuthorizationNumber());
        c.setClaimedAmount(r.claimedAmount());
        c.setStatus(ClaimStatus.DRAFT);
        c.setAccountId(inv.getAccountId());
        c.setPayerType(inv.getPayerType() == null ? null : inv.getPayerType().name());
        claims.save(c);
        events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "CLAIM_CREATED",
                c.getClaimNumber() + " to " + r.insurerName() + " on " + inv.getInvoiceNumber(), r.claimedAmount(), "InsuranceClaim", c.getId());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "CLAIM_CREATED", "InsuranceClaim",
                c.getId(), c.getPatientId(), r.claimedAmount().toPlainString());
        return claimMapper.toResponse(c);
    }

    private static final Map<ClaimStatus, Set<ClaimStatus>> CLAIM_FLOW = Map.of(
            ClaimStatus.DRAFT, EnumSet.of(ClaimStatus.SUBMITTED),
            ClaimStatus.SUBMITTED, EnumSet.of(ClaimStatus.QUERY_RAISED, ClaimStatus.APPROVED, ClaimStatus.PARTIALLY_APPROVED, ClaimStatus.REJECTED),
            ClaimStatus.QUERY_RAISED, EnumSet.of(ClaimStatus.SUBMITTED, ClaimStatus.REJECTED),
            ClaimStatus.APPROVED, EnumSet.of(ClaimStatus.SETTLED),
            ClaimStatus.PARTIALLY_APPROVED, EnumSet.of(ClaimStatus.SETTLED),
            ClaimStatus.REJECTED, EnumSet.noneOf(ClaimStatus.class),
            ClaimStatus.SETTLED, EnumSet.noneOf(ClaimStatus.class));

    @Transactional
    public InsuranceClaimResponse transitionClaim(UUID claimId, ClaimTransitionRequest r) {
        Scope scope = scopes.hospitalScope();
        InsuranceClaim c = claims.findByIdAndTenantIdAndHospitalId(claimId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Insurance claim"));
        if (!CLAIM_FLOW.get(c.getStatus()).contains(r.status())) {
            throw new InvalidStateTransitionException("A claim that is " + c.getStatus().name().toLowerCase().replace('_', ' ') + " cannot be marked " + r.status().name().toLowerCase().replace('_', ' ') + ".");
        }
        switch (r.status()) {
            case SUBMITTED -> c.setSubmittedAt(Instant.now());
            case APPROVED, PARTIALLY_APPROVED -> {
                if (r.approvedAmount() == null) {
                    throw new BusinessRuleException("APPROVED_AMOUNT_REQUIRED", "Enter the approved amount.");
                }
                if (r.approvedAmount().compareTo(c.getClaimedAmount()) > 0) {
                    throw new BusinessRuleException("APPROVED_EXCEEDS_CLAIM", "Approved amount cannot exceed the claimed amount.");
                }
                c.setApprovedAmount(r.approvedAmount());
            }
            case SETTLED -> {
                if (r.settledAmount() == null || r.settledAmount().compareTo(c.getApprovedAmount()) > 0) {
                    throw new BusinessRuleException("INVALID_SETTLEMENT", "Settlement amount must not exceed the approved amount.");
                }
                c.setSettledAmount(r.settledAmount());
                c.setSettledAt(Instant.now());
                Invoice inv = invoices.lock(scope, c.getInvoice().getId());
                inv.setPayerSettledAmount(inv.getPayerSettledAmount().add(r.settledAmount()));
                if (inv.getPayerAmount().signum() == 0) {
                    // Legacy claim on an invoice issued before payer split: the settlement pays the patient's balance.
                    inv.setPayerAmount(r.settledAmount().min(inv.getTotalAmount()));
                }
                invoices.recompute(inv);
                if (inv.getStatus() != InvoiceStatus.CANCELLED) {
                    inv.setStatus(inv.getBalanceDue().signum() == 0 ? InvoiceStatus.PAID
                            : inv.getPaidAmount().signum() > 0 ? InvoiceStatus.PARTIALLY_PAID : InvoiceStatus.ISSUED);
                }
                ledger.credit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.PAYER_SETTLEMENT, inv.getPatientId(), inv.getId(),
                        "CLAIM", c.getId(), r.settledAmount(), "Settlement " + c.getClaimNumber() + " by " + c.getInsurerName());
                events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "PAYER_SETTLED",
                        c.getClaimNumber() + " by " + c.getInsurerName() + " on " + inv.getInvoiceNumber(), r.settledAmount(), "InsuranceClaim", c.getId());
            }
            default -> { }
        }
        c.setStatus(r.status());
        c.setRemarks(r.remarks());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "CLAIM_" + r.status(), "InsuranceClaim",
                c.getId(), c.getPatientId(), r.remarks());
        return claimMapper.toResponse(c);
    }

    @Transactional(readOnly = true)
    public PageResponse<InsuranceClaimResponse> claims(ClaimStatus status, UUID patientId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<InsuranceClaim>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status),
                Specs.eq("patientId", patientId));
        return PageResponse.of(claims.findAll(spec, PageRequests.of(page, size, "createdAt,desc", Set.of("createdAt"), "createdAt,desc")),
                claimMapper::toResponse);
    }

    // ------------------------------------------------------------------ Phase 24: deposit refunds, payer shortfall, reconciliation

    /** Refund of an unused advance (maker): approved and paid out by someone else through the refund queue. */
    @Transactional
    public RefundResponse requestDepositRefund(UUID depositId, DepositRefundRequest r, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        var replay = replayRefund(scope, idempotencyKey);
        if (replay != null) {
            return replay;
        }
        Deposit d = deposits.lockById(depositId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Advance deposit"));
        if (r.refundMode() == PaymentMode.DEPOSIT || r.refundMode() == PaymentMode.INSURANCE) {
            throw new BusinessRuleException("INVALID_REFUND_MODE", "Refund by cash, card, UPI, net banking or cheque.");
        }
        BigDecimal reserved = refunds.findByDeposit_Id(d.getId()).stream()
                .filter(x -> x.getStatus() == RefundStatus.REQUESTED || x.getStatus() == RefundStatus.APPROVED)
                .map(Refund::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal available = d.getBalance().subtract(reserved);
        if (r.amount().compareTo(available) > 0) {
            throw new BusinessRuleException("REFUND_EXCEEDS_DEPOSIT", "Refund exceeds the unused deposit (" + available.max(BigDecimal.ZERO).toPlainString() + ").");
        }
        Refund f = new Refund();
        f.setTenantId(scope.tenantId());
        f.setHospitalId(scope.hospitalId());
        f.setRefundNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "RFD"));
        f.setDeposit(d);
        f.setAccountId(d.getAccountId());
        f.setPatientId(d.getPatientId());
        f.setAmount(r.amount());
        f.setReason(r.reason().trim());
        f.setRefundMode(r.refundMode());
        f.setStatus(RefundStatus.REQUESTED);
        f.setRequestedBy(scope.actor().userId());
        f.setIdempotencyKey(blankToNull(idempotencyKey));
        refunds.save(f);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "DEPOSIT_REFUND_REQUESTED", "Refund",
                f.getId(), d.getPatientId(), r.amount() + ": " + r.reason());
        events.record(scope.tenantId(), scope.hospitalId(), d.getAccountId(), "DEPOSIT_REFUND_REQUESTED",
                f.getRefundNumber() + " of " + d.getDepositNumber() + ": " + r.reason(), r.amount(), "Refund", f.getId());
        return refundMapper.toResponse(f);
    }

    public record DepositRefundRequest(
            @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.DecimalMin(value = "0.01", message = "Amount must be greater than zero")
            @jakarta.validation.constraints.Digits(integer = 12, fraction = 2) BigDecimal amount,
            @jakarta.validation.constraints.NotNull PaymentMode refundMode,
            @jakarta.validation.constraints.NotBlank(message = "Refund reason is required") @jakarta.validation.constraints.Size(max = 500) String reason) {
    }

    /**
     * Moves part of the payer's unpaid share to the patient (claim rejected or settled short). The invoice keeps its
     * total; only the split changes, with the reason recorded.
     */
    @Transactional
    public InvoiceDetail transferPayerShortfall(UUID invoiceId, BigDecimal amount, String reason) {
        Scope scope = scopes.hospitalScope();
        Invoice inv = invoices.lock(scope, invoiceId);
        if (inv.getStatus() == InvoiceStatus.DRAFT || inv.getStatus() == InvoiceStatus.CANCELLED) {
            throw new InvalidStateTransitionException("INVOICE_NOT_ISSUED", "Only an issued invoice has a payer share.");
        }
        boolean openClaim = claims.findByInvoice_Id(inv.getId()).stream().anyMatch(c -> c.getStatus() == ClaimStatus.SUBMITTED
                || c.getStatus() == ClaimStatus.QUERY_RAISED || c.getStatus() == ClaimStatus.APPROVED || c.getStatus() == ClaimStatus.PARTIALLY_APPROVED);
        if (openClaim) {
            throw new BusinessRuleException("CLAIM_STILL_OPEN", "A claim on this invoice is still open; settle or reject it first.");
        }
        BigDecimal unpaid = inv.getPayerAmount().subtract(inv.getPayerSettledAmount());
        if (amount.signum() <= 0 || amount.compareTo(unpaid) > 0) {
            throw new BusinessRuleException("SHORTFALL_INVALID", "Enter an amount up to the payer's unpaid share (" + unpaid.toPlainString() + ").");
        }
        inv.setPayerAmount(inv.getPayerAmount().subtract(amount));
        invoices.recompute(inv);
        if (inv.getBalanceDue().signum() > 0) {
            inv.setStatus(inv.getPaidAmount().signum() > 0 ? InvoiceStatus.PARTIALLY_PAID : InvoiceStatus.ISSUED);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "PAYER_SHORTFALL_TO_PATIENT", "Invoice",
                inv.getId(), inv.getPatientId(), amount + ": " + reason);
        events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "PAYER_SHORTFALL_TO_PATIENT",
                inv.getInvoiceNumber() + ": " + reason, amount, "Invoice", inv.getId());
        return invoices.detail(inv);
    }

    /**
     * A card / UPI / bank / cheque reference checked against the bank or gateway statement. Until then receipts say
     * the reference is not yet reconciled: a typed reference is not proof of payment.
     */
    @Transactional
    public Map<String, Object> reconcile(String kind, UUID id, String status, String note) {
        Scope scope = scopes.hospitalScope();
        if (!Set.of("RECONCILED", "DISPUTED").contains(status)) {
            throw new BusinessRuleException("INVALID_RECONCILIATION", "Mark the reference as reconciled or disputed.");
        }
        if ("deposit".equals(kind)) {
            Deposit d = deposits.lockById(id, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Advance deposit"));
            if ("NOT_REQUIRED".equals(d.getReconciliationStatus())) {
                throw new BusinessRuleException("RECONCILIATION_NOT_REQUIRED", "Cash needs no reconciliation.");
            }
            d.setReconciliationStatus(status);
            events.record(scope.tenantId(), scope.hospitalId(), d.getAccountId(), "DEPOSIT_" + status, d.getDepositNumber() + ": " + note, d.getAmount(), "Deposit", d.getId());
            audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "DEPOSIT_" + status, "Deposit", d.getId(), d.getPatientId(), note);
            return Map.of("id", d.getId(), "reconciliationStatus", status);
        }
        Payment p = payments.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment"));
        if ("NOT_REQUIRED".equals(p.getReconciliationStatus())) {
            throw new BusinessRuleException("RECONCILIATION_NOT_REQUIRED", "Cash and deposit adjustments need no reconciliation.");
        }
        p.setReconciliationStatus(status);
        p.setReconciledBy(scope.actor().userId());
        p.setReconciledAt(Instant.now());
        p.setReconciliationNote(note);
        events.record(scope.tenantId(), scope.hospitalId(), p.getAccountId(), "PAYMENT_" + status, p.getReceiptNumber() + ": " + note, p.getAmount(), "Payment", p.getId());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "PAYMENT_" + status, "Payment", p.getId(), p.getPatientId(), note);
        return Map.of("id", p.getId(), "reconciliationStatus", status);
    }

    @Transactional(readOnly = true)
    public PageResponse<LedgerEntryResponse> ledger(UUID patientId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<LedgerEntry>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId));
        return PageResponse.of(ledgerEntries.findAll(spec, PageRequests.of(page, size, "occurredAt,asc", Set.of("occurredAt"), "occurredAt,asc")),
                ledgerMapper::toResponse);
    }
}
