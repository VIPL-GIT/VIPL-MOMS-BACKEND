package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.dto.BillingDtos.AdmissionBalance;
import com.tattvamedha.moms.billing.dto.BillingDtos.CreditNoteLineView;
import com.tattvamedha.moms.billing.dto.BillingDtos.CreditNoteView;
import com.tattvamedha.moms.billing.dto.BillingDtos.DiscountRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.GenerateInvoiceRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.InvoiceDetail;
import com.tattvamedha.moms.billing.dto.response.InvoiceResponse;
import com.tattvamedha.moms.billing.entity.BillingAccount;
import com.tattvamedha.moms.billing.entity.BillingPolicy;
import com.tattvamedha.moms.billing.entity.Charge;
import com.tattvamedha.moms.billing.entity.CreditNote;
import com.tattvamedha.moms.billing.entity.Deposit;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.InvoiceLine;
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;
import com.tattvamedha.moms.billing.entity.enums.DepositStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceType;
import com.tattvamedha.moms.billing.entity.enums.LedgerEntryType;
import com.tattvamedha.moms.billing.entity.enums.PayerType;
import com.tattvamedha.moms.billing.entity.enums.PaymentStatus;
import com.tattvamedha.moms.billing.mapper.InvoiceLineMapper;
import com.tattvamedha.moms.billing.mapper.InvoiceMapper;
import com.tattvamedha.moms.billing.mapper.PaymentMapper;
import com.tattvamedha.moms.billing.repository.BillingAccountRepository;
import com.tattvamedha.moms.billing.repository.ChargeRepository;
import com.tattvamedha.moms.billing.repository.CreditNoteLineRepository;
import com.tattvamedha.moms.billing.repository.CreditNoteRepository;
import com.tattvamedha.moms.billing.repository.DepositRepository;
import com.tattvamedha.moms.billing.repository.InvoiceLineRepository;
import com.tattvamedha.moms.billing.repository.InvoiceRepository;
import com.tattvamedha.moms.billing.repository.PaymentRepository;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.billing.approval.BillingApprovalChecks;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Itemized invoicing (Flow I), per billing account since Phase 24.
 *
 * <p>Amounts: each line keeps its taxable value (gross), discount and GST; discounts reduce the taxable value
 * (exempt lines first, then taxable lines in proportion, with GST recomputed on the reduced value). Invoice total =
 * subtotal − discount + GST. At issue the total is split into the payer's share (from the account's payer details)
 * and the patient's share; the balance due is the patient's share less credit notes and payments, plus refunds.
 */
@Slf4j
@Service
public class InvoiceService {
    /** Queues push / in-app alerts through the outbox (optional so unit tests can construct this class without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.NotificationPublisher alerts;

    /** Used only for the capped total of very large lists (CappedPaging). */
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager cappedEntityManager;

    @org.springframework.beans.factory.annotation.Autowired
    private BillingAccountRepository accountRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private AccountService accounts;
    @org.springframework.beans.factory.annotation.Autowired
    private AccountEvents events;
    @org.springframework.beans.factory.annotation.Autowired
    private BillingPolicyService policies;
    @org.springframework.beans.factory.annotation.Autowired
    private CreditNoteRepository creditNotes;
    @org.springframework.beans.factory.annotation.Autowired
    private CreditNoteLineRepository creditNoteLines;

    private static final Set<String> SORTABLE = Set.of("createdAt", "issuedAt", "invoiceNumber", "totalAmount");
    static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final InvoiceRepository invoices;
    private final InvoiceLineRepository lines;
    private final ChargeRepository charges;
    private final PaymentRepository payments;
    private final DepositRepository deposits;
    private final InvoiceMapper invoiceMapper;
    private final InvoiceLineMapper lineMapper;
    private final PaymentMapper paymentMapper;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final LedgerWriter ledger;
    private final BigDecimal discountApprovalThresholdPercent;
    private final BillingApprovalChecks approvalChecks;

    public InvoiceService(InvoiceRepository invoices, InvoiceLineRepository lines, ChargeRepository charges,
                          PaymentRepository payments, DepositRepository deposits, InvoiceMapper invoiceMapper,
                          InvoiceLineMapper lineMapper, PaymentMapper paymentMapper, ScopeResolver scopes,
                          DocumentNumberService numbers, AuditPublisher audit, LedgerWriter ledger,
                          @Value("${moms.billing.discount-approval-threshold-percent:10}") BigDecimal threshold,
                          BillingApprovalChecks approvalChecks) {
        this.approvalChecks = approvalChecks;
        this.invoices = invoices;
        this.lines = lines;
        this.charges = charges;
        this.payments = payments;
        this.deposits = deposits;
        this.invoiceMapper = invoiceMapper;
        this.lineMapper = lineMapper;
        this.paymentMapper = paymentMapper;
        this.scopes = scopes;
        this.numbers = numbers;
        this.audit = audit;
        this.ledger = ledger;
        this.discountApprovalThresholdPercent = threshold;
    }

    // ------------------------------------------------------------------ draft

    @Transactional
    public InvoiceDetail generate(GenerateInvoiceRequest r) {
        Scope scope = scopes.hospitalScope();
        List<Charge> selected;
        if (r.chargeIds() != null && !r.chargeIds().isEmpty()) {
            selected = charges.findAllById(new HashSet<>(r.chargeIds()));
            if (selected.size() != new HashSet<>(r.chargeIds()).size()) {
                throw new ResourceNotFoundException("Charge");
            }
        } else {
            selected = charges.findAll(Specs.<Charge>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                    Specs.eq("patientId", r.patientId()), Specs.eq("status", ChargeStatus.UNBILLED),
                    Specs.eq("accountId", r.accountId()),
                    Specs.eq("encounterId", r.encounterId()), Specs.eq("admissionId", r.admissionId())));
            selected = new ArrayList<>(selected.stream().filter(c -> !awaitsCreditNote(c)).toList());
        }
        for (Charge c : selected) {
            if (!c.getTenantId().equals(scope.tenantId()) || !c.getHospitalId().equals(scope.hospitalId())
                    || !c.getPatientId().equals(r.patientId())) {
                throw new ResourceNotFoundException("Charge");
            }
            if (c.getStatus() == ChargeStatus.PENDING) {
                throw new BusinessRuleException("CHARGE_PENDING", "'" + c.getDescription() + "' is waiting for the department to confirm it was performed.");
            }
            if (c.getStatus() != ChargeStatus.UNBILLED) {
                throw new BusinessRuleException("CHARGE_ALREADY_BILLED", "'" + c.getDescription() + "' has already been billed or cancelled.");
            }
            if (awaitsCreditNote(c)) {
                throw new BusinessRuleException("CREDIT_NEEDS_CREDIT_NOTE",
                        "'" + c.getDescription() + "' credits a charge on an issued invoice; issue a credit note instead.");
            }
        }
        if (selected.isEmpty()) {
            throw new BusinessRuleException("NOTHING_TO_BILL", "There are no unbilled charges for this patient.");
        }
        Set<UUID> accountIds = new HashSet<>();
        selected.forEach(c -> accountIds.add(c.getAccountId()));
        if (accountIds.size() > 1) {
            throw new BusinessRuleException("CHARGES_FROM_SEVERAL_VISITS",
                    "The selected charges belong to more than one visit. Invoice each OPD visit or admission separately.");
        }
        BillingAccount account = accountIds.iterator().next() == null ? null : accounts.get(scope, accountIds.iterator().next());
        BigDecimal net = selected.stream().map(Charge::getNetAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (net.signum() < 0) {
            throw new BusinessRuleException("CREDIT_EXCEEDS_CHARGES", "The selected credits are larger than the charges; issue a credit note instead.");
        }
        selected.sort(java.util.Comparator.comparing(Charge::getChargedAt).thenComparing(Charge::getCreatedAt,
                java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));
        Charge first = selected.get(0);
        Invoice inv = new Invoice();
        inv.setTenantId(scope.tenantId());
        inv.setHospitalId(scope.hospitalId());
        inv.setInvoiceNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "INV"));
        inv.setPatientId(r.patientId());
        inv.setPatientName(first.getPatientName());
        inv.setPatientUhid(first.getPatientUhid());
        inv.setAccountId(account == null ? null : account.getId());
        inv.setEncounterId(r.encounterId() != null ? r.encounterId() : account == null ? null : account.getEncounterId());
        inv.setAdmissionId(r.admissionId() != null ? r.admissionId() : account == null ? null : account.getAdmissionId());
        inv.setInvoiceType(r.invoiceType());
        inv.setPayerType(account != null ? payerType(account) : r.payerType() == null ? PayerType.SELF : r.payerType());
        inv.setStatus(InvoiceStatus.DRAFT);
        inv.setDueDate(r.dueDate());
        inv.setNotes(r.notes());
        inv.setFinalBill(r.finalBill());
        inv.setDiscountAmount(BigDecimal.ZERO);
        inv.setPaidAmount(BigDecimal.ZERO);
        inv.setRefundedAmount(BigDecimal.ZERO);
        inv.setSubtotal(BigDecimal.ZERO);
        inv.setTaxAmount(BigDecimal.ZERO);
        inv.setTotalAmount(BigDecimal.ZERO);
        inv.setBalanceDue(BigDecimal.ZERO);
        invoices.save(inv);
        for (Charge c : selected) {
            InvoiceLine l = new InvoiceLine();
            l.setTenantId(scope.tenantId());
            l.setHospitalId(scope.hospitalId());
            l.setInvoice(inv);
            l.setCharge(c);
            l.setDescription(c.getDescription());
            l.setChargeCategory(c.getChargeCategory());
            l.setHsnSacCode(c.getHsnSacCode());
            l.setQuantity(c.getQuantity());
            l.setUnitPrice(c.getUnitPrice());
            l.setTaxPercent(c.getTaxPercent());
            l.setGrossAmount(c.getGrossAmount());
            l.setTaxAmount(c.getTaxAmount());
            l.setNetAmount(c.getNetAmount());
            l.setDiscountAmount(BigDecimal.ZERO);
            l.setFinalTaxAmount(c.getTaxAmount());
            l.setFinalNetAmount(c.getNetAmount());
            l.setActive(true);
            lines.save(l);
            c.setStatus(ChargeStatus.BILLED);
        }
        recompute(inv);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_DRAFTED", "Invoice",
                inv.getId(), inv.getPatientId(), selected.size() + " line(s)");
        if (account != null) {
            events.record(scope.tenantId(), scope.hospitalId(), account.getId(), "INVOICE_DRAFTED",
                    inv.getInvoiceNumber() + (inv.isFinalBill() ? " (final bill)" : "") + ", " + selected.size() + " line(s)",
                    inv.getTotalAmount(), "Invoice", inv.getId());
        }
        log.info("Invoice drafted id={} number={} lines={} total={}", inv.getId(), inv.getInvoiceNumber(), selected.size(), inv.getTotalAmount());
        return detail(inv);
    }

    /** A credit whose original charge is on an issued invoice goes to a credit note, never to a new invoice. */
    boolean awaitsCreditNote(Charge c) {
        if (c.getQuantity().signum() >= 0 || c.getCreditsChargeId() == null || c.getStatus() != ChargeStatus.UNBILLED) {
            return false;
        }
        return originalOnIssuedInvoice(c.getCreditsChargeId()) != null;
    }

    /** The issued invoice holding a charge, or null. */
    Invoice originalOnIssuedInvoice(UUID chargeId) {
        return cappedEntityManager.createQuery("""
                        select l.invoice from InvoiceLine l
                        where l.charge.id = :c and l.active = true and l.invoice.status <> :draft and l.invoice.status <> :cancelled""", Invoice.class)
                .setParameter("c", chargeId).setParameter("draft", InvoiceStatus.DRAFT).setParameter("cancelled", InvoiceStatus.CANCELLED)
                .getResultStream().findFirst().orElse(null);
    }

    static PayerType payerType(BillingAccount a) {
        try {
            return PayerType.valueOf(a.getPayerType());
        } catch (RuntimeException e) {
            return PayerType.OTHER;
        }
    }

    // ------------------------------------------------------------------ discounts

    /**
     * Applies a discount within the user's limit (cashier or supervisor limit from the hospital policy). Above it the
     * discount is refused, or recorded as a request ({@code requestApproval}) for another person with a higher limit.
     */
    @Transactional
    public InvoiceDetail applyDiscount(UUID invoiceId, DiscountRequest r) {
        Scope scope = scopes.hospitalScope();
        Invoice inv = lock(scope, invoiceId);
        if (inv.getStatus() != InvoiceStatus.DRAFT) {
            throw new InvalidStateTransitionException("Discounts can only be applied before the invoice is issued.");
        }
        BigDecimal eligible = eligibleForDiscount(inv);
        if (r.amount().compareTo(eligible) > 0) {
            throw new BusinessRuleException("DISCOUNT_EXCEEDS_ELIGIBLE",
                    "Discount exceeds the discountable amount (" + eligible.setScale(2, RoundingMode.HALF_UP) + ").");
        }
        BigDecimal percent = percentOf(inv, r.amount());
        BillingPolicy p = policies.effective(scope.tenantId(), scope.hospitalId());
        boolean supervisor = scope.actor().has("billing.discount.approve");
        boolean policyAdmin = scope.actor().has("billing.policy.manage");
        BigDecimal cashierLimit = p.getId() == null ? discountApprovalThresholdPercent : p.getCashierDiscountLimitPercent();
        BigDecimal limit = policyAdmin ? HUNDRED : supervisor ? p.getSupervisorDiscountLimitPercent() : cashierLimit;
        if (r.amount().signum() == 0) {
            allocateDiscount(inv, BigDecimal.ZERO);
            inv.setDiscountStatus("NONE");
            inv.setDiscountReason(null);
            inv.setDiscountPercent(null);
            recompute(inv);
            return detail(inv);
        }
        if (percent.compareTo(limit) > 0) {
            if (!r.requestApproval()) {
                throw new ScopeViolationException("DISCOUNT_APPROVAL_REQUIRED",
                        "Discounts above " + limit.stripTrailingZeros().toPlainString() + "% require approval by an authorised billing supervisor.");
            }
            inv.setDiscountStatus("PENDING");
            inv.setDiscountRequestedAmount(r.amount());
            inv.setDiscountRequestedReason(r.reason().trim());
            inv.setDiscountRequestedBy(scope.actor().userId());
            inv.setDiscountRequestedAt(Instant.now());
            inv.setDiscountPercent(percent);
            inv.setDiscountRejectionReason(null);
            audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_DISCOUNT_REQUESTED", "Invoice",
                    inv.getId(), inv.getPatientId(), r.amount() + " (" + percent + "%): " + r.reason());
            events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "DISCOUNT_REQUESTED",
                    inv.getInvoiceNumber() + " " + percent + "%: " + r.reason().trim(), r.amount(), "Invoice", inv.getId());
            return detail(inv);
        }
        grantDiscount(scope, inv, r.amount(), percent, r.reason().trim(),
                policyAdmin ? "billing.policy.manage" : supervisor ? "billing.discount.approve" : "billing.discount.apply");
        return detail(inv);
    }

    /** A pending discount approved by someone other than the requester, within their own limit. */
    @Transactional
    public InvoiceDetail approveDiscount(UUID invoiceId) {
        Scope scope = scopes.hospitalScope();
        Invoice inv = lock(scope, invoiceId);
        if (!"PENDING".equals(inv.getDiscountStatus()) || inv.getStatus() != InvoiceStatus.DRAFT) {
            throw new InvalidStateTransitionException("DISCOUNT_NOT_PENDING", "There is no discount waiting for approval on this invoice.");
        }
        // Second person by default; the hospital may allow the person who asked to approve it (Settings > Second-person checks).
        boolean samePerson = Objects.equals(inv.getDiscountRequestedBy(), scope.actor().userId());
        if (samePerson && approvalChecks.secondPersonRequired(BillingApprovalChecks.DISCOUNT, scope.tenantId(), scope.hospitalId())) {
            throw new ScopeViolationException("SELF_APPROVAL_NOT_ALLOWED", "A discount must be approved by someone other than the person who asked for it.");
        }
        BillingPolicy p = policies.effective(scope.tenantId(), scope.hospitalId());
        boolean policyAdmin = scope.actor().has("billing.policy.manage");
        BigDecimal percent = percentOf(inv, inv.getDiscountRequestedAmount());
        if (!policyAdmin && percent.compareTo(p.getSupervisorDiscountLimitPercent()) > 0) {
            throw new ScopeViolationException("DISCOUNT_ABOVE_LIMIT", "This discount (" + percent + "%) is above your approval limit of "
                    + p.getSupervisorDiscountLimitPercent().stripTrailingZeros().toPlainString() + "%; a hospital administrator must approve it.");
        }
        if (inv.getDiscountRequestedAmount().compareTo(eligibleForDiscount(inv)) > 0) {
            throw new BusinessRuleException("DISCOUNT_EXCEEDS_ELIGIBLE", "The invoice changed; the requested discount is now larger than the discountable amount.");
        }
        grantDiscount(scope, inv, inv.getDiscountRequestedAmount(), percent, inv.getDiscountRequestedReason(),
                policyAdmin ? "billing.policy.manage" : "billing.discount.approve");
        if (samePerson) {
            audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_DISCOUNT_SELF_APPROVED", "Invoice",
                    inv.getId(), inv.getPatientId(), "Requested and approved by the same person (hospital allows one-person approval).");
        }
        return detail(inv);
    }

    @Transactional
    public InvoiceDetail rejectDiscount(UUID invoiceId, String reason) {
        Scope scope = scopes.hospitalScope();
        Invoice inv = lock(scope, invoiceId);
        if (!"PENDING".equals(inv.getDiscountStatus())) {
            throw new InvalidStateTransitionException("DISCOUNT_NOT_PENDING", "There is no discount waiting for approval on this invoice.");
        }
        inv.setDiscountStatus("REJECTED");
        inv.setDiscountRejectionReason(reason);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_DISCOUNT_REJECTED", "Invoice",
                inv.getId(), inv.getPatientId(), reason);
        events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "DISCOUNT_REJECTED",
                inv.getInvoiceNumber() + ": " + reason, inv.getDiscountRequestedAmount(), "Invoice", inv.getId());
        return detail(inv);
    }

    private void grantDiscount(Scope scope, Invoice inv, BigDecimal amount, BigDecimal percent, String reason, String permission) {
        BigDecimal before = inv.getTotalAmount();
        allocateDiscount(inv, amount);
        inv.setDiscountReason(reason);
        inv.setDiscountApprovedBy(scope.actor().userId());
        inv.setDiscountApprovedAt(Instant.now());
        inv.setDiscountApprovalPermission(permission);
        inv.setDiscountPercent(percent);
        inv.setDiscountStatus("APPROVED");
        recompute(inv);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_DISCOUNT_APPLIED", "Invoice",
                inv.getId(), inv.getPatientId(), amount + " (" + percent + "%): " + reason + " [" + permission + "]");
        events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "DISCOUNT_APPLIED",
                inv.getInvoiceNumber() + ": " + before + " -> " + inv.getTotalAmount() + ", " + percent + "% (" + reason + ") under " + permission,
                amount, "Invoice", inv.getId());
    }

    private BigDecimal eligibleForDiscount(Invoice inv) {
        return activeLines(inv).stream().filter(l -> l.getCharge().isDiscountAllowed() && l.getGrossAmount().signum() > 0)
                .map(InvoiceLine::getGrossAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal percentOf(Invoice inv, BigDecimal amount) {
        BigDecimal base = activeLines(inv).stream().map(InvoiceLine::getNetAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return base.signum() == 0 ? BigDecimal.ZERO : amount.multiply(HUNDRED).divide(base, 2, RoundingMode.HALF_UP);
    }

    /**
     * Spreads a discount over the discountable lines as a reduction of their taxable value: exempt lines first (no tax
     * effect), then taxable lines in proportion to their value, with GST recomputed on what remains.
     */
    void allocateDiscount(Invoice inv, BigDecimal amount) {
        List<InvoiceLine> all = activeLines(inv);
        for (InvoiceLine l : all) {
            l.setDiscountAmount(BigDecimal.ZERO);
            l.setFinalTaxAmount(l.getTaxAmount());
            l.setFinalNetAmount(l.getNetAmount());
        }
        BigDecimal remaining = amount;
        List<InvoiceLine> eligible = all.stream().filter(l -> l.getCharge().isDiscountAllowed() && l.getGrossAmount().signum() > 0).toList();
        for (InvoiceLine l : eligible) {
            if (remaining.signum() == 0) {
                break;
            }
            if (l.getTaxPercent().signum() == 0) {
                BigDecimal d = remaining.min(l.getGrossAmount());
                apply(l, d);
                remaining = remaining.subtract(d);
            }
        }
        List<InvoiceLine> taxable = eligible.stream().filter(l -> l.getTaxPercent().signum() > 0).toList();
        BigDecimal base = taxable.stream().map(InvoiceLine::getGrossAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal spread = remaining;
        for (int i = 0; i < taxable.size() && remaining.signum() > 0; i++) {
            InvoiceLine l = taxable.get(i);
            BigDecimal d = i == taxable.size() - 1 ? remaining
                    : spread.multiply(l.getGrossAmount()).divide(base, 2, RoundingMode.HALF_UP).min(remaining);
            d = d.min(l.getGrossAmount());
            apply(l, d);
            remaining = remaining.subtract(d);
        }
    }

    private static void apply(InvoiceLine l, BigDecimal d) {
        BigDecimal taxable = l.getGrossAmount().subtract(d);
        BigDecimal tax = d.signum() == 0 ? l.getTaxAmount()
                : taxable.multiply(l.getTaxPercent()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        l.setDiscountAmount(d);
        l.setFinalTaxAmount(tax);
        l.setFinalNetAmount(taxable.add(tax));
    }

    // ------------------------------------------------------------------ issue / cancel

    @Transactional
    public InvoiceDetail issue(UUID invoiceId) {
        Scope scope = scopes.hospitalScope();
        Invoice inv = lock(scope, invoiceId);
        if (inv.getStatus() != InvoiceStatus.DRAFT) {
            throw new InvalidStateTransitionException("This invoice has already been issued.");
        }
        if ("PENDING".equals(inv.getDiscountStatus())) {
            throw new BusinessRuleException("DISCOUNT_APPROVAL_PENDING", "A discount on this invoice is waiting for approval; approve or reject it first.");
        }
        BillingAccount account = inv.getAccountId() == null ? null : accountRepository.findById(inv.getAccountId()).orElse(null);
        BigDecimal payer = account == null ? BigDecimal.ZERO : payerShare(account, inv);
        inv.setPayerAmount(payer);
        if (account != null) {
            inv.setPayerType(payerType(account));
        }
        recompute(inv);
        inv.setStatus(inv.getBalanceDue().signum() == 0 ? InvoiceStatus.PAID : InvoiceStatus.ISSUED);
        inv.setIssuedAt(Instant.now());
        if (inv.getDiscountAmount().signum() > 0) {
            ledger.credit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.DISCOUNT, inv.getPatientId(), inv.getId(),
                    "INVOICE", inv.getId(), discountEffect(inv), "Discount on " + inv.getInvoiceNumber());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_ISSUED", "Invoice",
                inv.getId(), inv.getPatientId(), inv.getTotalAmount().toPlainString());
        events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "INVOICE_ISSUED",
                inv.getInvoiceNumber() + (payer.signum() > 0 ? " (payer " + payer.toPlainString() + ", patient " + inv.getPatientAmount().toPlainString() + ")" : ""),
                inv.getTotalAmount(), "Invoice", inv.getId());
        log.info("Invoice issued id={} total={} payer={}", inv.getId(), inv.getTotalAmount(), payer);
        if (alerts != null) {
            alerts.toPatient(scope.tenantId(), scope.hospitalId(), "PAYMENT_RECEIPT", "invoice-issued:" + inv.getId(),
                    inv.getPatientId(), "moms://invoices", java.util.Map.of(), "Invoice", inv.getId());
        }
        return detail(inv);
    }

    /** How much the discount lowered the amount charged (line nets before minus after). */
    private BigDecimal discountEffect(Invoice inv) {
        return activeLines(inv).stream().map(l -> l.getNetAmount().subtract(finalNet(l))).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * The payer's share of this invoice, computed cumulatively over the account so a coverage limit and deductible
     * apply once per visit: share = min(limit, max(0, eligible − deductible) × (100 − co-pay)%) − already allocated.
     */
    BigDecimal payerShare(BillingAccount a, Invoice inv) {
        if ("SELF".equals(a.getPayerType())) {
            return BigDecimal.ZERO;
        }
        Set<String> excluded = new HashSet<>();
        if (a.getPayerExcludedCategories() != null) {
            Arrays.stream(a.getPayerExcludedCategories().split(",")).map(s -> s.trim().toUpperCase(Locale.ROOT)).filter(s -> !s.isEmpty()).forEach(excluded::add);
        }
        BigDecimal eligible = BigDecimal.ZERO;
        BigDecimal allocated = BigDecimal.ZERO;
        for (Invoice other : invoices.findByAccountIdOrderByCreatedAtAsc(a.getId())) {
            if (other.getStatus() == InvoiceStatus.CANCELLED || other.getStatus() == InvoiceStatus.DRAFT || other.getId().equals(inv.getId())) {
                continue;
            }
            eligible = eligible.add(eligibleForPayer(other, excluded));
            allocated = allocated.add(other.getPayerAmount());
        }
        eligible = eligible.add(eligibleForPayer(inv, excluded));
        BigDecimal deductible = a.getPayerDeductible() == null ? BigDecimal.ZERO : a.getPayerDeductible();
        BigDecimal copay = a.getPayerCopayPercent() == null ? BigDecimal.ZERO : a.getPayerCopayPercent();
        BigDecimal target = eligible.subtract(deductible).max(BigDecimal.ZERO)
                .multiply(HUNDRED.subtract(copay)).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        if (a.getPayerCoverageLimit() != null) {
            target = target.min(a.getPayerCoverageLimit());
        }
        return target.subtract(allocated).max(BigDecimal.ZERO).min(totalOf(inv));
    }

    private BigDecimal eligibleForPayer(Invoice inv, Set<String> excluded) {
        BigDecimal sum = activeLines(inv).stream().filter(l -> !excluded.contains(l.getChargeCategory()))
                .map(InvoiceService::finalNet).reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.max(BigDecimal.ZERO);
    }

    private BigDecimal totalOf(Invoice inv) {
        return activeLines(inv).stream().map(InvoiceService::finalNet).reduce(BigDecimal.ZERO, BigDecimal::add).max(BigDecimal.ZERO);
    }

    @Transactional
    public InvoiceDetail cancel(UUID invoiceId, String reason) {
        Scope scope = scopes.hospitalScope();
        Invoice inv = lock(scope, invoiceId);
        if (inv.getStatus() == InvoiceStatus.CANCELLED) {
            throw new InvalidStateTransitionException("This invoice is already cancelled.");
        }
        boolean hasPayments = payments.findByInvoice_IdOrderByReceivedAtAsc(inv.getId()).stream()
                .anyMatch(p -> p.getStatus() == PaymentStatus.COMPLETED);
        if (hasPayments) {
            throw new BusinessRuleException("INVOICE_HAS_PAYMENTS", "Reverse or refund the payments before cancelling this invoice.");
        }
        if (!creditNotes.findByInvoiceIdOrderByIssuedAtAsc(inv.getId()).isEmpty()) {
            throw new BusinessRuleException("INVOICE_HAS_CREDIT_NOTES", "An invoice with credit notes cannot be cancelled.");
        }
        if (inv.getPayerSettledAmount().signum() > 0) {
            throw new BusinessRuleException("INVOICE_HAS_PAYER_SETTLEMENT", "The payer has already paid towards this invoice.");
        }
        for (InvoiceLine l : lines.findByInvoice_IdOrderByCreatedAtAsc(inv.getId())) {
            l.setActive(false);
            l.getCharge().setStatus(ChargeStatus.UNBILLED); // charges return to the unbilled pool
        }
        if (inv.getStatus() != InvoiceStatus.DRAFT && inv.getDiscountAmount().signum() > 0) {
            ledger.debit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.INVOICE_CANCELLED, inv.getPatientId(), inv.getId(),
                    "INVOICE", inv.getId(), discountEffect(inv), "Discount withdrawn: " + inv.getInvoiceNumber());
        }
        inv.setStatus(InvoiceStatus.CANCELLED);
        inv.setCancelledAt(Instant.now());
        inv.setCancellationReason(reason);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_CANCELLED", "Invoice",
                inv.getId(), inv.getPatientId(), reason);
        events.record(scope.tenantId(), scope.hospitalId(), inv.getAccountId(), "INVOICE_CANCELLED",
                inv.getInvoiceNumber() + ": " + reason, inv.getTotalAmount(), "Invoice", inv.getId());
        return detail(inv);
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public InvoiceDetail get(UUID invoiceId) {
        Scope scope = scopes.hospitalScope();
        return detail(invoices.findByIdAndTenantIdAndHospitalId(invoiceId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice")));
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceResponse> list(UUID patientId, UUID admissionId, InvoiceStatus status, InvoiceType type,
                                              String q, int page, int size, String sort) {
        return list(patientId, admissionId, null, status, type, null, q, page, size, sort);
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceResponse> list(UUID patientId, UUID admissionId, UUID accountId, InvoiceStatus status, InvoiceType type,
                                              String discountStatus, String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<Invoice>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId),
                Specs.eq("admissionId", admissionId), Specs.eq("accountId", accountId), Specs.eq("status", status),
                Specs.eq("invoiceType", type), Specs.eq("discountStatus", discountStatus),
                Specs.search(q, "invoiceNumber", "patientName", "patientUhid"));
        return com.tattvamedha.moms.common.persistence.CappedPaging.page(invoices, cappedEntityManager, Invoice.class, spec, PageRequests.of(page, size, sort, SORTABLE, "createdAt,desc"), invoiceMapper::toResponse);
    }

    /**
     * Used by admission-service before completing a discharge. For an inpatient account the discharge is cleared
     * only after the financial settlement (room charges finalised, everything invoiced, the patient's share paid);
     * insurance/TPA receivables may remain open.
     */
    @Transactional(readOnly = true)
    public AdmissionBalance admissionBalance(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        BigDecimal unbilled = charges.findAll(Specs.<Charge>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                        Specs.eq("admissionId", admissionId)))
                .stream().filter(c -> c.getStatus() == ChargeStatus.UNBILLED || c.getStatus() == ChargeStatus.PENDING)
                .map(Charge::getNetAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Invoice> invs = invoices.findByTenantIdAndHospitalIdAndAdmissionId(scope.tenantId(), scope.hospitalId(), admissionId)
                .stream().filter(i -> i.getStatus() != InvoiceStatus.CANCELLED).toList();
        BigDecimal invoiced = invs.stream().map(Invoice::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = invs.stream().map(Invoice::getPaidAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal due = invs.stream().filter(i -> i.getStatus() != InvoiceStatus.DRAFT).map(Invoice::getBalanceDue).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal drafts = invs.stream().filter(i -> i.getStatus() == InvoiceStatus.DRAFT).map(Invoice::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal payer = invs.stream().filter(i -> i.getStatus() != InvoiceStatus.DRAFT)
                .map(i -> i.getPayerAmount().subtract(i.getPayerSettledAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal depositsAvailable = deposits.findAll(Specs.<Deposit>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                        Specs.eq("admissionId", admissionId), Specs.eq("status", DepositStatus.ACTIVE)))
                .stream().map(Deposit::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);
        var account = accountRepository.forAdmission(scope.tenantId(), scope.hospitalId(), admissionId);
        boolean settled = account.map(a -> "SETTLED".equals(a.getStatus())).orElse(false);
        boolean nothingOwed = unbilled.signum() <= 0 && due.signum() <= 0 && drafts.signum() <= 0;
        boolean cleared = account.isPresent() ? settled && nothingOwed : nothingOwed;
        String message = cleared ? "Financially settled" : account.isPresent() && !settled
                ? "Billing has not settled this admission yet (final bill and payment)." : "Charges or dues are outstanding.";
        return new AdmissionBalance(admissionId, unbilled.add(drafts), invoiced, paid, due, depositsAvailable, cleared,
                account.map(BillingAccount::getStatus).orElse(null), payer, message);
    }

    // ------------------------------------------------------------------ helpers

    Invoice lock(Scope scope, UUID invoiceId) {
        return invoices.lockById(invoiceId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice"));
    }

    List<InvoiceLine> activeLines(Invoice inv) {
        return lines.findByInvoice_IdOrderByCreatedAtAsc(inv.getId()).stream().filter(InvoiceLine::isActive).toList();
    }

    static BigDecimal finalNet(InvoiceLine l) {
        return l.getFinalNetAmount() == null ? l.getNetAmount() : l.getFinalNetAmount();
    }

    static BigDecimal finalTax(InvoiceLine l) {
        return l.getFinalTaxAmount() == null ? l.getTaxAmount() : l.getFinalTaxAmount();
    }

    /** Recomputes the totals from the lines and the payments; the payer share is fixed at issue. */
    void recompute(Invoice inv) {
        List<InvoiceLine> active = activeLines(inv);
        BigDecimal subtotal = active.stream().map(InvoiceLine::getGrossAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal discount = active.stream().map(InvoiceLine::getDiscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tax = active.stream().map(InvoiceService::finalTax).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal total = active.stream().map(InvoiceService::finalNet).reduce(BigDecimal.ZERO, BigDecimal::add).max(BigDecimal.ZERO);
        inv.setSubtotal(subtotal);
        inv.setDiscountAmount(discount);
        inv.setTaxAmount(tax);
        inv.setTotalAmount(total);
        BigDecimal cgst = tax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        inv.setCgstAmount(cgst);
        inv.setSgstAmount(tax.subtract(cgst));
        inv.setIgstAmount(BigDecimal.ZERO);
        BigDecimal payer = inv.getPayerAmount().min(total);
        inv.setPayerAmount(payer);
        inv.setPatientAmount(total.subtract(payer));
        inv.setBalanceDue(patientOutstanding(inv).max(BigDecimal.ZERO));
    }

    /** Patient's share less credit applied to it, less payments, plus refunds (negative = overpaid). */
    static BigDecimal patientOutstanding(Invoice inv) {
        BigDecimal patientCredit = inv.getCreditAmount().min(inv.getPatientAmount());
        return inv.getPatientAmount().subtract(patientCredit).subtract(inv.getPaidAmount()).add(inv.getRefundedAmount());
    }

    /** What the patient has paid beyond their share (credit notes, payer settling more): may be refunded. */
    static BigDecimal refundable(Invoice inv) {
        return patientOutstanding(inv).negate().max(BigDecimal.ZERO);
    }

    InvoiceDetail detail(Invoice inv) {
        String accountNumber = inv.getAccountId() == null ? null
                : accountRepository.findById(inv.getAccountId()).map(BillingAccount::getAccountNumber).orElse(null);
        return new InvoiceDetail(invoiceMapper.toResponse(inv),
                lines.findByInvoice_IdOrderByCreatedAtAsc(inv.getId()).stream().filter(InvoiceLine::isActive).map(lineMapper::toResponse).toList(),
                payments.findByInvoice_IdOrderByReceivedAtAsc(inv.getId()).stream().map(paymentMapper::toResponse).toList(),
                creditNotes.findByInvoiceIdOrderByIssuedAtAsc(inv.getId()).stream().map(this::creditNoteView).toList(),
                accountNumber, refundable(inv));
    }

    CreditNoteView creditNoteView(CreditNote n) {
        return new CreditNoteView(n.getId(), n.getCreditNoteNumber(), n.getAccountId(), n.getInvoiceId(), n.getAmount(), n.getReason(),
                n.getIssuedByName(), n.getIssuedAt(), creditNoteLines.findByCreditNoteIdOrderByCreatedAtAsc(n.getId()).stream()
                .map(l -> new CreditNoteLineView(l.getChargeId(), l.getOriginalChargeId(), l.getDescription(), l.getAmount())).toList());
    }

    static boolean sameScope(Invoice i, Scope s) {
        return Objects.equals(i.getTenantId(), s.tenantId()) && Objects.equals(i.getHospitalId(), s.hospitalId());
    }
}
