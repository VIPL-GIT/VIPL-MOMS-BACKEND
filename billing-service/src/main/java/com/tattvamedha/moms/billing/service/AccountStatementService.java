package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.dto.BillingDtos.CreditNoteView;
import com.tattvamedha.moms.billing.dto.BillingDtos.PaymentRequest;
import com.tattvamedha.moms.billing.dto.response.ChargeResponse;
import com.tattvamedha.moms.billing.dto.response.DepositResponse;
import com.tattvamedha.moms.billing.dto.response.InsuranceClaimResponse;
import com.tattvamedha.moms.billing.dto.response.InvoiceResponse;
import com.tattvamedha.moms.billing.dto.response.PaymentResponse;
import com.tattvamedha.moms.billing.dto.response.RefundResponse;
import com.tattvamedha.moms.billing.entity.BillingAccount;
import com.tattvamedha.moms.billing.entity.Charge;
import com.tattvamedha.moms.billing.entity.Deposit;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.Refund;
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;
import com.tattvamedha.moms.billing.entity.enums.DepositStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.entity.enums.PaymentMode;
import com.tattvamedha.moms.billing.entity.enums.RefundStatus;
import com.tattvamedha.moms.billing.mapper.ChargeMapper;
import com.tattvamedha.moms.billing.mapper.DepositMapper;
import com.tattvamedha.moms.billing.mapper.InsuranceClaimMapper;
import com.tattvamedha.moms.billing.mapper.InvoiceMapper;
import com.tattvamedha.moms.billing.mapper.PaymentMapper;
import com.tattvamedha.moms.billing.mapper.RefundMapper;
import com.tattvamedha.moms.billing.repository.ChargeRepository;
import com.tattvamedha.moms.billing.repository.CreditNoteRepository;
import com.tattvamedha.moms.billing.repository.DepositRepository;
import com.tattvamedha.moms.billing.repository.InsuranceClaimRepository;
import com.tattvamedha.moms.billing.repository.InvoiceRepository;
import com.tattvamedha.moms.billing.repository.PaymentRepository;
import com.tattvamedha.moms.billing.repository.RefundRepository;
import com.tattvamedha.moms.billing.room.RoomChargeEngine;
import com.tattvamedha.moms.billing.room.RoomChargeEngine.RoomStatement;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 24: the running statement of an account (interim bill), the settlement checklist and the financial
 * settlement itself. All totals are computed from charges, invoices, payments, deposits and refunds; none are stored.
 */
@Service
@RequiredArgsConstructor
public class AccountStatementService {

    private final AccountService accounts;
    private final ChargeRepository charges;
    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final DepositRepository deposits;
    private final RefundRepository refunds;
    private final InsuranceClaimRepository claims;
    private final CreditNoteRepository creditNotes;
    private final InvoiceService invoiceService;
    private final CreditNoteService creditNoteService;
    private final PaymentService paymentService;
    private final RoomChargeEngine rooms;
    private final AccountEvents events;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;
    private final ChargeMapper chargeMapper;
    private final InvoiceMapper invoiceMapper;
    private final PaymentMapper paymentMapper;
    private final DepositMapper depositMapper;
    private final RefundMapper refundMapper;
    private final InsuranceClaimMapper claimMapper;

    public record CategoryTotal(String category, int lines, BigDecimal taxable, BigDecimal tax, BigDecimal amount) {
    }

    public record Totals(BigDecimal grossCharges, BigDecimal credits, BigDecimal discounts, BigDecimal tax, BigDecimal netCharges,
                         BigDecimal unbilled, BigDecimal pending, BigDecimal draftInvoices, BigDecimal invoiced, BigDecimal creditNotes,
                         BigDecimal payerShare, BigDecimal payerSettled, BigDecimal payerReceivable, BigDecimal patientShare,
                         BigDecimal patientPaid, BigDecimal refundsPaid, BigDecimal depositsReceived, BigDecimal depositsApplied,
                         BigDecimal depositsRefunded, BigDecimal depositBalance, BigDecimal patientDue, BigDecimal refundableCredit,
                         BigDecimal netPayable, BigDecimal creditsAwaitingNote) {
    }

    public record Check(String code, boolean ok, String message) {
    }

    public record Statement(AccountService.AccountRow account, Map<String, Object> payer, String roomPolicy, RoomStatement room,
                            List<CategoryTotal> categories, List<ChargeResponse> charges, List<InvoiceResponse> invoices,
                            List<CreditNoteView> creditNotes, List<PaymentResponse> payments, List<DepositResponse> deposits,
                            List<RefundResponse> refunds, List<InsuranceClaimResponse> claims, Totals totals,
                            List<Check> settlementChecks, boolean readyToSettle, List<Map<String, Object>> history, Instant generatedAt) {
    }

    /** The running statement. With {@code refresh} the room charges are first brought up to date. */
    @Transactional
    public Statement statement(UUID accountId, boolean refresh) {
        Scope scope = scopes.hospitalScope();
        BillingAccount a = accounts.get(scope, accountId);
        RoomStatement room = rooms.reconcile(scope, a, refresh && "OPEN".equals(a.getStatus()));
        return build(scope, a, room);
    }

    Statement build(Scope scope, BillingAccount a, RoomStatement room) {
        charges.flush();
        List<Charge> cs = charges.findByAccountIdOrderByChargedAtAscCreatedAtAsc(a.getId());
        List<Invoice> invs = invoices.findByAccountIdOrderByCreatedAtAsc(a.getId());
        List<Deposit> deps = deposits.findByAccountIdOrderByReceivedAtAsc(a.getId());
        List<Refund> refs = refunds.findByAccountIdOrderByCreatedAtAsc(a.getId());
        var notes = creditNotes.findByAccountIdOrderByIssuedAtAsc(a.getId());

        Map<String, CategoryTotal> byCat = new LinkedHashMap<>();
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal credits = BigDecimal.ZERO;
        BigDecimal unbilled = BigDecimal.ZERO;
        BigDecimal pending = BigDecimal.ZERO;
        BigDecimal awaitingNote = BigDecimal.ZERO;
        for (Charge c : cs) {
            if (c.getStatus() == ChargeStatus.CANCELLED) {
                continue;
            }
            if (c.getStatus() == ChargeStatus.PENDING) {
                pending = pending.add(c.getNetAmount());
                continue;
            }
            if (c.getNetAmount().signum() >= 0) {
                gross = gross.add(c.getNetAmount());
            } else {
                credits = credits.add(c.getNetAmount().negate());
            }
            if (c.getStatus() == ChargeStatus.UNBILLED) {
                if (invoiceService.awaitsCreditNote(c)) {
                    awaitingNote = awaitingNote.add(c.getNetAmount().negate());
                } else {
                    unbilled = unbilled.add(c.getNetAmount());
                }
            }
            byCat.merge(c.getChargeCategory(), new CategoryTotal(c.getChargeCategory(), 1, c.getGrossAmount(), c.getTaxAmount(), c.getNetAmount()),
                    (x, y) -> new CategoryTotal(x.category(), x.lines() + 1, x.taxable().add(y.taxable()), x.tax().add(y.tax()), x.amount().add(y.amount())));
        }
        BigDecimal discounts = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        BigDecimal drafts = BigDecimal.ZERO;
        BigDecimal invoiced = BigDecimal.ZERO;
        BigDecimal creditTotal = BigDecimal.ZERO;
        BigDecimal payer = BigDecimal.ZERO;
        BigDecimal payerSettled = BigDecimal.ZERO;
        BigDecimal patientShare = BigDecimal.ZERO;
        BigDecimal due = BigDecimal.ZERO;
        BigDecimal refundable = BigDecimal.ZERO;
        boolean pendingDiscount = false;
        for (Invoice i : invs) {
            if (i.getStatus() == InvoiceStatus.CANCELLED) {
                continue;
            }
            if (i.getStatus() == InvoiceStatus.DRAFT) {
                drafts = drafts.add(i.getTotalAmount());
                pendingDiscount |= "PENDING".equals(i.getDiscountStatus());
                continue;
            }
            discounts = discounts.add(i.getDiscountAmount());
            tax = tax.add(i.getTaxAmount());
            invoiced = invoiced.add(i.getTotalAmount());
            creditTotal = creditTotal.add(i.getCreditAmount());
            payer = payer.add(i.getPayerAmount());
            payerSettled = payerSettled.add(i.getPayerSettledAmount());
            patientShare = patientShare.add(i.getPatientAmount());
            due = due.add(i.getBalanceDue());
            refundable = refundable.add(InvoiceService.refundable(i));
        }
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal paymentRefunds = BigDecimal.ZERO;
        BigDecimal depositRefunds = BigDecimal.ZERO;
        BigDecimal openRefunds = BigDecimal.ZERO;
        var pays = payments.findByAccountIdOrderByReceivedAtAsc(a.getId());
        for (var p : pays) {
            if (p.getStatus() == com.tattvamedha.moms.billing.entity.enums.PaymentStatus.COMPLETED) {
                paid = paid.add(p.getAmount());
            }
        }
        for (Refund r : refs) {
            if (r.getStatus() == RefundStatus.PAID) {
                if (r.getDeposit() != null) {
                    depositRefunds = depositRefunds.add(r.getAmount());
                } else {
                    paymentRefunds = paymentRefunds.add(r.getAmount());
                }
            } else if (r.getStatus() == RefundStatus.REQUESTED || r.getStatus() == RefundStatus.APPROVED) {
                openRefunds = openRefunds.add(r.getAmount());
            }
        }
        BigDecimal depReceived = deps.stream().map(Deposit::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal depBalance = deps.stream().filter(d -> d.getStatus() == DepositStatus.ACTIVE).map(Deposit::getBalance).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal depApplied = deps.stream().map(d -> d.getAmount().subtract(d.getBalance()).subtract(d.getRefundedAmount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal patientDue = due.add(drafts).add(unbilled.max(BigDecimal.ZERO));
        BigDecimal net = gross.subtract(credits).subtract(discounts);
        Totals t = new Totals(gross, credits, discounts, tax, net, unbilled, pending, drafts, invoiced, creditTotal, payer, payerSettled,
                payer.subtract(payerSettled).max(BigDecimal.ZERO), patientShare, paid, paymentRefunds, depReceived, depApplied,
                depositRefunds, depBalance, patientDue, refundable, patientDue.subtract(depBalance).subtract(refundable), awaitingNote);

        List<Check> checks = new ArrayList<>();
        boolean ipd = "IPD".equals(a.getAccountType());
        if (ipd) {
            String st = room == null ? null : room.admissionStatus();
            checks.add(new Check("CLINICAL_DISCHARGE", "DISCHARGE_INITIATED".equals(st) || "DISCHARGED".equals(st),
                    "DISCHARGE_INITIATED".equals(st) || "DISCHARGED".equals(st) ? "Doctor has authorised the discharge"
                            : "Waiting for the doctor to authorise the discharge"));
            checks.add(new Check("ROOM_CHARGES_FINAL", a.getRoomChargesThrough() != null, a.getRoomChargesThrough() != null
                    ? "Room charges finalised" : "Finalise room charges (stops further room days)"));
            if (room != null && !room.available()) {
                checks.add(new Check("OCCUPANCY_AVAILABLE", false, room.warnings().isEmpty() ? "Bed occupancy unavailable" : room.warnings().get(0)));
            }
        }
        checks.add(new Check("PENDING_SERVICES", pending.signum() == 0, pending.signum() == 0 ? "No services waiting for confirmation"
                : "Services ordered but not yet confirmed as performed (" + pending.toPlainString() + "): confirm or cancel them"));
        checks.add(new Check("CREDIT_NOTES", awaitingNote.signum() == 0, awaitingNote.signum() == 0 ? "No credits waiting"
                : "Returns / reversals of invoiced charges need a credit note (" + awaitingNote.toPlainString() + ")"));
        checks.add(new Check("ALL_INVOICED", unbilled.signum() == 0 && drafts.signum() == 0, unbilled.signum() == 0 && drafts.signum() == 0
                ? "Every charge is on an issued invoice" : "Charges not yet on an issued invoice: " + unbilled.add(drafts).toPlainString()));
        checks.add(new Check("DISCOUNT_APPROVALS", !pendingDiscount, pendingDiscount ? "A discount is waiting for approval" : "No discount waiting"));
        boolean depositUsable = depBalance.signum() > 0 && due.signum() > 0;
        checks.add(new Check("DEPOSITS_APPLIED", !depositUsable, depositUsable ? "Apply the available deposit to the bill" : "Deposits applied"));
        boolean nothingInvoicedYet = unbilled.add(drafts).signum() > 0;
        checks.add(new Check("PATIENT_BALANCE", due.signum() == 0, due.signum() != 0 ? "Patient still owes " + due.toPlainString()
                : nothingInvoicedYet ? "Nothing owed on issued invoices yet (charges still to be invoiced)" : "Patient's share fully paid"));
        BigDecimal leftover = depBalance.add(refundable).subtract(openRefunds);
        checks.add(new Check("REFUNDS", leftover.signum() <= 0, leftover.signum() <= 0 ? "No money left to refund"
                : "Refund or retain the patient's credit of " + leftover.toPlainString() + " (request a refund)"));
        boolean ready = checks.stream().allMatch(Check::ok);
        if (t.payerReceivable().signum() > 0) {
            checks.add(new Check("PAYER_RECEIVABLE", true, "Payer still owes " + t.payerReceivable().toPlainString() + " (does not block settlement)"));
        }

        Map<String, Object> payerView = new LinkedHashMap<>();
        payerView.put("payerType", a.getPayerType());
        payerView.put("payerName", a.getPayerName());
        payerView.put("policyNumber", a.getPayerPolicyNumber());
        payerView.put("memberId", a.getPayerMemberId());
        payerView.put("preauthNumber", a.getPayerPreauthNumber());
        payerView.put("tariffClass", a.getPayerTariffClass());
        payerView.put("coverageLimit", a.getPayerCoverageLimit());
        payerView.put("copayPercent", a.getPayerCopayPercent());
        payerView.put("deductible", a.getPayerDeductible());
        payerView.put("excludedCategories", a.getPayerExcludedCategories());
        payerView.put("notes", a.getPayerNotes());

        List<RefundResponse> refundViews = refs.stream().map(refundMapper::toResponse).toList();
        List<InsuranceClaimResponse> claimViews = new ArrayList<>();
        for (Invoice i : invs) {
            claims.findByInvoice_Id(i.getId()).forEach(c -> claimViews.add(claimMapper.toResponse(c)));
        }
        return new Statement(accounts.row(a), payerView, room == null ? null : room.policy(), room,
                new ArrayList<>(byCat.values()), cs.stream().map(chargeMapper::toResponse).toList(),
                invs.stream().map(invoiceMapper::toResponse).toList(), notes.stream().map(invoiceService::creditNoteView).toList(),
                pays.stream().map(paymentMapper::toResponse).toList(), deps.stream().map(depositMapper::toResponse).toList(),
                refundViews, claimViews, t, checks, ready, events.list(a.getId(), 200), Instant.now());
    }

    /**
     * Finalises the room charges of an inpatient whose discharge the doctor has authorised: the final period is posted
     * now and no further room days accrue, whatever time the bed is released.
     */
    @Transactional
    public Statement finalizeRoomCharges(UUID accountId) {
        Scope scope = scopes.hospitalScope();
        BillingAccount a = accounts.lock(scope, accountId);
        if (!"IPD".equals(a.getAccountType())) {
            throw new BusinessRuleException("NOT_INPATIENT", "Room charges apply to inpatient accounts only.");
        }
        if (a.getRoomChargesThrough() != null) {
            return statement(accountId, true);
        }
        var occ = rooms.occupancy(scope, a.getAdmissionId())
                .orElseThrow(() -> new BusinessRuleException("OCCUPANCY_UNAVAILABLE", "Bed occupancy could not be loaded; try again."));
        if (!"DISCHARGE_INITIATED".equals(occ.status()) && !"DISCHARGED".equals(occ.status())) {
            throw new BusinessRuleException("DISCHARGE_NOT_AUTHORISED",
                    "Room charges are finalised after the doctor authorises the discharge (clinical discharge comes first).");
        }
        a.setRoomChargesThrough(rooms.now());
        RoomStatement room = rooms.reconcile(scope, a, true);
        events.record(scope.tenantId(), scope.hospitalId(), a.getId(), "ROOM_CHARGES_FINALISED", "No room charges after this time", null, null, null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "ROOM_CHARGES_FINALISED", "BillingAccount", a.getId(), a.getPatientId(), null);
        return build(scope, a, room);
    }

    /**
     * Applies the account's (and the patient's unallocated) deposits to its open invoices, oldest first. The
     * Idempotency-Key makes a repeated click do nothing more.
     */
    @Transactional
    public Statement applyDeposits(UUID accountId, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 80) {
            throw new BusinessRuleException("IDEMPOTENCY_KEY_REQUIRED", "Include an Idempotency-Key header.");
        }
        BillingAccount a = accounts.lock(scope, accountId);
        List<Deposit> usable = new ArrayList<>(deposits.findByAccountIdOrderByReceivedAtAsc(a.getId()));
        int n = 0;
        for (Invoice inv : invoices.findByAccountIdOrderByCreatedAtAsc(a.getId())) {
            if (inv.getStatus() != InvoiceStatus.ISSUED && inv.getStatus() != InvoiceStatus.PARTIALLY_PAID) {
                continue;
            }
            for (Deposit d : usable) {
                Invoice fresh = invoices.findById(inv.getId()).orElseThrow();
                if (fresh.getBalanceDue().signum() == 0) {
                    break;
                }
                if (d.getStatus() != DepositStatus.ACTIVE || d.getBalance().signum() == 0) {
                    continue;
                }
                BigDecimal amount = d.getBalance().min(fresh.getBalanceDue());
                paymentService.pay(inv.getId(), new PaymentRequest(amount, PaymentMode.DEPOSIT, null, d.getId()),
                        idempotencyKey + ":" + (n++));
            }
        }
        if (n == 0) {
            throw new BusinessRuleException("NOTHING_TO_APPLY", "There is no unused deposit and open invoice to apply it to.");
        }
        return statement(accountId, false);
    }

    /** Financial settlement: every check must pass. The payer may still owe its share. */
    @Transactional
    public Statement settle(UUID accountId, String note) {
        Scope scope = scopes.hospitalScope();
        BillingAccount a = accounts.lock(scope, accountId);
        if ("SETTLED".equals(a.getStatus())) {
            throw new BusinessRuleException("ALREADY_SETTLED", "This account is already settled.");
        }
        if (!"OPEN".equals(a.getStatus())) {
            throw new BusinessRuleException("ACCOUNT_NOT_OPEN", "This account is closed.");
        }
        RoomStatement room = rooms.reconcile(scope, a, true);
        Statement s = build(scope, a, room);
        List<String> failed = s.settlementChecks().stream().filter(c -> !c.ok()).map(Check::message).toList();
        if (!failed.isEmpty()) {
            throw new BusinessRuleException("SETTLEMENT_NOT_READY", "Not ready to settle: " + String.join("; ", failed));
        }
        a.setStatus("SETTLED");
        a.setSettledAt(Instant.now());
        a.setSettledBy(scope.actor().userId());
        a.setSettledByName(ActorResolver.currentDisplayName());
        a.setSettlementNote(note);
        a.setSettlementCount(a.getSettlementCount() + 1);
        a.setLateChargePending(false);
        events.record(scope.tenantId(), scope.hospitalId(), a.getId(), "ACCOUNT_SETTLED",
                "Settlement " + a.getSettlementCount() + (note == null || note.isBlank() ? "" : ": " + note), s.totals().netCharges(), null, null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "ACCOUNT_SETTLED", "BillingAccount", a.getId(),
                a.getPatientId(), "settlement " + a.getSettlementCount());
        return build(scope, a, room);
    }

    /** Reopens a settled account (correction after settlement); the reason is kept in the history. */
    @Transactional
    public Statement reopen(UUID accountId, String reason) {
        Scope scope = scopes.hospitalScope();
        BillingAccount a = accounts.lock(scope, accountId);
        if (!"SETTLED".equals(a.getStatus())) {
            throw new BusinessRuleException("ACCOUNT_NOT_SETTLED", "Only a settled account can be reopened.");
        }
        a.setStatus("OPEN");
        events.record(scope.tenantId(), scope.hospitalId(), a.getId(), "ACCOUNT_REOPENED", reason, null, null, null);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "ACCOUNT_REOPENED", "BillingAccount", a.getId(), a.getPatientId(), reason);
        return statement(accountId, false);
    }

    public List<CreditNoteView> issueCreditNotes(UUID accountId, String reason) {
        return creditNoteService.issue(accountId, reason);
    }
}
