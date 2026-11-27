package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.dto.BillingDtos.AdmissionBalance;
import com.tattvamedha.moms.billing.dto.BillingDtos.DiscountRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.GenerateInvoiceRequest;
import com.tattvamedha.moms.billing.dto.BillingDtos.InvoiceDetail;
import com.tattvamedha.moms.billing.dto.response.InvoiceResponse;
import com.tattvamedha.moms.billing.entity.Charge;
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
import com.tattvamedha.moms.billing.repository.ChargeRepository;
import com.tattvamedha.moms.billing.repository.DepositRepository;
import com.tattvamedha.moms.billing.repository.InvoiceLineRepository;
import com.tattvamedha.moms.billing.repository.InvoiceRepository;
import com.tattvamedha.moms.billing.repository.PaymentRepository;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Itemized invoicing (Flow I). */
@Slf4j
@Service
public class InvoiceService {
    /** Queues push / in-app alerts through the outbox (optional so unit tests can construct this class without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.outbox.NotificationPublisher alerts;

    /** Used only for the capped total of very large lists (CappedPaging). */
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager cappedEntityManager;

    private static final Set<String> SORTABLE = Set.of("createdAt", "issuedAt", "invoiceNumber", "totalAmount");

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

    public InvoiceService(InvoiceRepository invoices, InvoiceLineRepository lines, ChargeRepository charges,
                          PaymentRepository payments, DepositRepository deposits, InvoiceMapper invoiceMapper,
                          InvoiceLineMapper lineMapper, PaymentMapper paymentMapper, ScopeResolver scopes,
                          DocumentNumberService numbers, AuditPublisher audit, LedgerWriter ledger,
                          @Value("${moms.billing.discount-approval-threshold-percent:10}") BigDecimal threshold) {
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
                    Specs.eq("encounterId", r.encounterId()), Specs.eq("admissionId", r.admissionId())));
        }
        for (Charge c : selected) {
            if (!c.getTenantId().equals(scope.tenantId()) || !c.getHospitalId().equals(scope.hospitalId())
                    || !c.getPatientId().equals(r.patientId())) {
                throw new ResourceNotFoundException("Charge");
            }
            if (c.getStatus() != ChargeStatus.UNBILLED) {
                throw new BusinessRuleException("CHARGE_ALREADY_BILLED", "'" + c.getDescription() + "' has already been billed or cancelled.");
            }
        }
        if (selected.isEmpty()) {
            throw new BusinessRuleException("NOTHING_TO_BILL", "There are no unbilled charges for this patient.");
        }
        Charge first = selected.get(0);
        Invoice inv = new Invoice();
        inv.setTenantId(scope.tenantId());
        inv.setHospitalId(scope.hospitalId());
        inv.setInvoiceNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "INV"));
        inv.setPatientId(r.patientId());
        inv.setPatientName(first.getPatientName());
        inv.setPatientUhid(first.getPatientUhid());
        inv.setEncounterId(r.encounterId());
        inv.setAdmissionId(r.admissionId());
        inv.setInvoiceType(r.invoiceType());
        inv.setPayerType(r.payerType() == null ? PayerType.SELF : r.payerType());
        inv.setStatus(InvoiceStatus.DRAFT);
        inv.setDueDate(r.dueDate());
        inv.setNotes(r.notes());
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
            l.setActive(true);
            lines.save(l);
            c.setStatus(ChargeStatus.BILLED);
        }
        recompute(inv);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_DRAFTED", "Invoice",
                inv.getId(), inv.getPatientId(), selected.size() + " line(s)");
        log.info("Invoice drafted id={} number={} lines={} total={}", inv.getId(), inv.getInvoiceNumber(), selected.size(), inv.getTotalAmount());
        return detail(inv);
    }

    @Transactional
    public InvoiceDetail applyDiscount(UUID invoiceId, DiscountRequest r) {
        Scope scope = scopes.hospitalScope();
        Invoice inv = lock(scope, invoiceId);
        if (inv.getStatus() != InvoiceStatus.DRAFT) {
            throw new InvalidStateTransitionException("Discounts can only be applied before the invoice is issued.");
        }
        BigDecimal discountable = lines.findByInvoice_IdOrderByCreatedAtAsc(inv.getId()).stream()
                .filter(InvoiceLine::isActive).filter(l -> l.getCharge().isDiscountAllowed())
                .map(InvoiceLine::getNetAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (r.amount().compareTo(discountable) > 0) {
            throw new BusinessRuleException("DISCOUNT_EXCEEDS_ELIGIBLE",
                    "Discount exceeds the discountable amount (" + discountable.setScale(2, RoundingMode.HALF_UP) + ").");
        }
        BigDecimal gross = inv.getSubtotal().add(inv.getTaxAmount());
        BigDecimal percent = gross.signum() == 0 ? BigDecimal.ZERO
                : r.amount().multiply(BigDecimal.valueOf(100)).divide(gross, 2, RoundingMode.HALF_UP);
        if (percent.compareTo(discountApprovalThresholdPercent) > 0 && !scope.actor().has("billing.discount.approve")) {
            throw new ScopeViolationException("DISCOUNT_APPROVAL_REQUIRED",
                    "Discounts above " + discountApprovalThresholdPercent + "% require approval by an authorised billing supervisor.");
        }
        inv.setDiscountAmount(r.amount());
        inv.setDiscountReason(r.reason());
        inv.setDiscountApprovedBy(scope.actor().userId());
        recompute(inv);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_DISCOUNT_APPLIED", "Invoice",
                inv.getId(), inv.getPatientId(), r.amount() + " (" + percent + "%): " + r.reason());
        return detail(inv);
    }

    @Transactional
    public InvoiceDetail issue(UUID invoiceId) {
        Scope scope = scopes.hospitalScope();
        Invoice inv = lock(scope, invoiceId);
        if (inv.getStatus() != InvoiceStatus.DRAFT) {
            throw new InvalidStateTransitionException("This invoice has already been issued.");
        }
        inv.setStatus(inv.getTotalAmount().signum() == 0 ? InvoiceStatus.PAID : InvoiceStatus.ISSUED);
        inv.setIssuedAt(Instant.now());
        if (inv.getDiscountAmount().signum() > 0) {
            ledger.credit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.DISCOUNT, inv.getPatientId(), inv.getId(),
                    "INVOICE", inv.getId(), inv.getDiscountAmount(), "Discount on " + inv.getInvoiceNumber());
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_ISSUED", "Invoice",
                inv.getId(), inv.getPatientId(), inv.getTotalAmount().toPlainString());
        log.info("Invoice issued id={} total={}", inv.getId(), inv.getTotalAmount());
        if (alerts != null) {
            alerts.toPatient(scope.tenantId(), scope.hospitalId(), "PAYMENT_RECEIPT", "invoice-issued:" + inv.getId(),
                    inv.getPatientId(), "moms://invoices", java.util.Map.of(), "Invoice", inv.getId());
        }
        return detail(inv);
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
        for (InvoiceLine l : lines.findByInvoice_IdOrderByCreatedAtAsc(inv.getId())) {
            l.setActive(false);
            l.getCharge().setStatus(ChargeStatus.UNBILLED); // charges return to the unbilled pool
        }
        if (inv.getStatus() != InvoiceStatus.DRAFT && inv.getDiscountAmount().signum() > 0) {
            ledger.debit(scope.tenantId(), scope.hospitalId(), LedgerEntryType.INVOICE_CANCELLED, inv.getPatientId(), inv.getId(),
                    "INVOICE", inv.getId(), inv.getDiscountAmount(), "Discount withdrawn: " + inv.getInvoiceNumber());
        }
        inv.setStatus(InvoiceStatus.CANCELLED);
        inv.setCancelledAt(Instant.now());
        inv.setCancellationReason(reason);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "INVOICE_CANCELLED", "Invoice",
                inv.getId(), inv.getPatientId(), reason);
        return detail(inv);
    }

    @Transactional(readOnly = true)
    public InvoiceDetail get(UUID invoiceId) {
        Scope scope = scopes.hospitalScope();
        return detail(invoices.findByIdAndTenantIdAndHospitalId(invoiceId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice")));
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceResponse> list(UUID patientId, UUID admissionId, InvoiceStatus status, InvoiceType type,
                                              String q, int page, int size, String sort) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<Invoice>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("patientId", patientId),
                Specs.eq("admissionId", admissionId), Specs.eq("status", status), Specs.eq("invoiceType", type),
                Specs.search(q, "invoiceNumber", "patientName", "patientUhid"));
        return com.tattvamedha.moms.common.persistence.CappedPaging.page(invoices, cappedEntityManager, Invoice.class, spec, PageRequests.of(page, size, sort, SORTABLE, "createdAt,desc"), invoiceMapper::toResponse);
    }

    /** Used by admission-service for discharge clearance. */
    @Transactional(readOnly = true)
    public AdmissionBalance admissionBalance(UUID admissionId) {
        Scope scope = scopes.hospitalScope();
        BigDecimal unbilled = charges.findAll(Specs.<Charge>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                        Specs.eq("admissionId", admissionId), Specs.eq("status", ChargeStatus.UNBILLED)))
                .stream().map(Charge::getNetAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Invoice> invs = invoices.findByTenantIdAndHospitalIdAndAdmissionId(scope.tenantId(), scope.hospitalId(), admissionId)
                .stream().filter(i -> i.getStatus() != InvoiceStatus.CANCELLED).toList();
        BigDecimal invoiced = invs.stream().map(Invoice::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = invs.stream().map(Invoice::getPaidAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal due = invs.stream().map(Invoice::getBalanceDue).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal depositsAvailable = deposits.findAll(Specs.<Deposit>all(Specs.hospital(scope.tenantId(), scope.hospitalId()),
                        Specs.eq("admissionId", admissionId), Specs.eq("status", DepositStatus.ACTIVE)))
                .stream().map(Deposit::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean cleared = unbilled.signum() <= 0 && due.signum() <= 0;
        return new AdmissionBalance(admissionId, unbilled, invoiced, paid, due, depositsAvailable, cleared);
    }

    // ------------------------------------------------------------------ helpers

    Invoice lock(Scope scope, UUID invoiceId) {
        return invoices.lockById(invoiceId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice"));
    }

    void recompute(Invoice inv) {
        List<InvoiceLine> active = lines.findByInvoice_IdOrderByCreatedAtAsc(inv.getId()).stream().filter(InvoiceLine::isActive).toList();
        BigDecimal subtotal = active.stream().map(InvoiceLine::getGrossAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tax = active.stream().map(InvoiceLine::getTaxAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal total = subtotal.add(tax).subtract(inv.getDiscountAmount()).max(BigDecimal.ZERO);
        inv.setSubtotal(subtotal);
        inv.setTaxAmount(tax);
        inv.setTotalAmount(total);
        inv.setBalanceDue(total.subtract(inv.getPaidAmount()).add(inv.getRefundedAmount()).max(BigDecimal.ZERO));
    }

    InvoiceDetail detail(Invoice inv) {
        return new InvoiceDetail(invoiceMapper.toResponse(inv),
                lines.findByInvoice_IdOrderByCreatedAtAsc(inv.getId()).stream().filter(InvoiceLine::isActive).map(lineMapper::toResponse).toList(),
                payments.findByInvoice_IdOrderByReceivedAtAsc(inv.getId()).stream().map(paymentMapper::toResponse).toList());
    }

    static boolean sameScope(Invoice i, Scope s) {
        return Objects.equals(i.getTenantId(), s.tenantId()) && Objects.equals(i.getHospitalId(), s.hospitalId());
    }
}
