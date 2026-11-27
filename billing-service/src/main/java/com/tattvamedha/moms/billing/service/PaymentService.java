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
        return invoices.detail(inv);
    }

    // ------------------------------------------------------------------ refunds

    @Transactional
    public RefundResponse requestRefund(UUID invoiceId, RefundRequest r) {
        Scope scope = scopes.hospitalScope();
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
        refunds.save(f);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "REFUND_REQUESTED", "Refund",
                f.getId(), inv.getPatientId(), r.amount() + ": " + r.reason());
        return refundMapper.toResponse(f);
    }

    @Transactional
    public RefundResponse approveRefund(UUID refundId) {
        Scope scope = scopes.hospitalScope();
        Refund f = refund(scope, refundId);
        if (f.getStatus() != RefundStatus.REQUESTED) {
            throw new InvalidStateTransitionException("Only a requested refund can be approved.");
        }
        if (Objects.equals(f.getRequestedBy(), scope.actor().userId())) {
            throw new ScopeViolationException("SELF_APPROVAL_NOT_ALLOWED", "A refund must be approved by someone other than the requester.");
        }
        f.setStatus(RefundStatus.APPROVED);
        f.setApprovedBy(scope.actor().userId());
        f.setApprovedAt(Instant.now());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "REFUND_APPROVED", "Refund",
                f.getId(), f.getInvoice().getPatientId(), null);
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
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "REFUND_REJECTED", "Refund",
                f.getId(), f.getInvoice().getPatientId(), reason);
        return refundMapper.toResponse(f);
    }

    @Transactional
    public RefundResponse markRefundPaid(UUID refundId, String transactionReference) {
        Scope scope = scopes.hospitalScope();
        Refund f = refund(scope, refundId);
        if (f.getStatus() != RefundStatus.APPROVED) {
            throw new InvalidStateTransitionException("Only an approved refund can be paid out.");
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
        return refundMapper.toResponse(f);
    }

    private Refund refund(Scope scope, UUID id) {
        return refunds.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Refund"));
    }

    // ------------------------------------------------------------------ deposits

    @Transactional
    public DepositResponse collectDeposit(DepositRequest r) {
        Scope scope = scopes.hospitalScope();
        if (r.paymentMode() == PaymentMode.DEPOSIT || r.paymentMode() == PaymentMode.INSURANCE) {
            throw new BusinessRuleException("INVALID_DEPOSIT_MODE", "Advance deposits must be paid by cash, card, UPI, net banking or cheque.");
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
        deposits.save(d);
        ledger.credit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.DEPOSIT_RECEIVED, r.patientId(), null,
                "DEPOSIT", d.getId(), r.amount(), "Advance " + d.getDepositNumber());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "DEPOSIT_RECEIVED", "Deposit",
                d.getId(), r.patientId(), r.amount().toPlainString());
        return depositMapper.toResponse(d);
    }

    @Transactional(readOnly = true)
    public PageResponse<DepositResponse> deposits(UUID patientId, UUID admissionId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<Deposit>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId),
                Specs.eq("admissionId", admissionId));
        return PageResponse.of(deposits.findAll(spec, PageRequests.of(page, size, "receivedAt,desc", Set.of("receivedAt"), "receivedAt,desc")),
                depositMapper::toResponse);
    }

    /** Refund work-queue for approvers and cashiers (scoped to the caller's hospital). */
    @Transactional(readOnly = true)
    public PageResponse<RefundResponse> refunds(RefundStatus status, UUID invoiceId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<Refund>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status),
                Specs.eq("invoice.id", invoiceId));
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
        if (r.claimedAmount().compareTo(inv.getTotalAmount()) > 0) {
            throw new BusinessRuleException("CLAIM_EXCEEDS_INVOICE", "The claimed amount exceeds the invoice total.");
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
        claims.save(c);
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

    @Transactional(readOnly = true)
    public PageResponse<LedgerEntryResponse> ledger(UUID patientId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<LedgerEntry>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId));
        return PageResponse.of(ledgerEntries.findAll(spec, PageRequests.of(page, size, "occurredAt,asc", Set.of("occurredAt"), "occurredAt,asc")),
                ledgerMapper::toResponse);
    }
}
