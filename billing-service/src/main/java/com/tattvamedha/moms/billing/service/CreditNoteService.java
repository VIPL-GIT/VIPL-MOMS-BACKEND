package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.dto.BillingDtos.CreditNoteView;
import com.tattvamedha.moms.billing.entity.BillingAccount;
import com.tattvamedha.moms.billing.entity.Charge;
import com.tattvamedha.moms.billing.entity.CreditNote;
import com.tattvamedha.moms.billing.entity.CreditNoteLine;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.enums.ChargeStatus;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.repository.ChargeRepository;
import com.tattvamedha.moms.billing.repository.CreditNoteLineRepository;
import com.tattvamedha.moms.billing.repository.CreditNoteRepository;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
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
 * Phase 24: credit notes. A reversal or a medicine return whose original charge is on an issued invoice is credited
 * against that invoice by a numbered credit note; the invoice and its PDF stay exactly as issued. The credit first
 * reduces what the patient owes on that invoice; anything the patient has already paid beyond it becomes refundable.
 */
@Service
@RequiredArgsConstructor
public class CreditNoteService {

    private final ChargeRepository charges;
    private final CreditNoteRepository notes;
    private final CreditNoteLineRepository noteLines;
    private final InvoiceService invoices;
    private final AccountService accounts;
    private final AccountEvents events;
    private final DocumentNumberService numbers;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    /** Credits of the account that wait for a credit note, grouped by the invoice they credit. */
    @Transactional(readOnly = true)
    public Map<Invoice, List<Charge>> eligible(BillingAccount a) {
        Map<UUID, Invoice> byId = new LinkedHashMap<>();
        Map<Invoice, List<Charge>> out = new LinkedHashMap<>();
        for (Charge c : charges.findByAccountIdOrderByChargedAtAscCreatedAtAsc(a.getId())) {
            if (c.getStatus() != ChargeStatus.UNBILLED || c.getQuantity().signum() >= 0 || c.getCreditsChargeId() == null) {
                continue;
            }
            Invoice inv = invoices.originalOnIssuedInvoice(c.getCreditsChargeId());
            if (inv == null) {
                continue;
            }
            Invoice key = byId.computeIfAbsent(inv.getId(), k -> inv);
            out.computeIfAbsent(key, k -> new ArrayList<>()).add(c);
        }
        return out;
    }

    @Transactional
    public List<CreditNoteView> issue(UUID accountId, String reason) {
        Scope scope = scopes.hospitalScope();
        BillingAccount a = accounts.lock(scope, accountId);
        Map<Invoice, List<Charge>> due = eligible(a);
        if (due.isEmpty()) {
            throw new BusinessRuleException("NOTHING_TO_CREDIT", "There are no returns or reversals of invoiced charges to credit on this account.");
        }
        List<CreditNoteView> out = new ArrayList<>();
        for (Map.Entry<Invoice, List<Charge>> e : due.entrySet()) {
            Invoice inv = invoices.lock(scope, e.getKey().getId());
            if (inv.getStatus() == InvoiceStatus.CANCELLED || inv.getStatus() == InvoiceStatus.DRAFT) {
                continue;
            }
            BigDecimal amount = e.getValue().stream().map(c -> c.getNetAmount().abs()).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal room = inv.getTotalAmount().subtract(inv.getCreditAmount());
            if (amount.compareTo(room) > 0) {
                throw new BusinessRuleException("CREDIT_EXCEEDS_INVOICE", "Credits (" + amount + ") exceed what is left on invoice "
                        + inv.getInvoiceNumber() + " (" + room + ").");
            }
            CreditNote n = new CreditNote();
            n.setTenantId(scope.tenantId());
            n.setHospitalId(scope.hospitalId());
            n.setCreditNoteNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "CN"));
            n.setAccountId(a.getId());
            n.setInvoiceId(inv.getId());
            n.setPatientId(inv.getPatientId());
            n.setAmount(amount);
            n.setReason(reason.trim());
            n.setIssuedBy(scope.actor().userId());
            n.setIssuedByName(ActorResolver.currentDisplayName());
            n.setIssuedAt(Instant.now());
            notes.save(n);
            for (Charge c : e.getValue()) {
                CreditNoteLine l = new CreditNoteLine();
                l.setTenantId(scope.tenantId());
                l.setHospitalId(scope.hospitalId());
                l.setCreditNoteId(n.getId());
                l.setChargeId(c.getId());
                l.setOriginalChargeId(c.getCreditsChargeId());
                l.setDescription(c.getDescription());
                l.setAmount(c.getNetAmount().abs());
                noteLines.save(l);
                c.setStatus(ChargeStatus.BILLED);
                c.setCreditNoteId(n.getId());
            }
            inv.setCreditAmount(inv.getCreditAmount().add(amount));
            invoices.recompute(inv);
            if (inv.getBalanceDue().signum() == 0 && inv.getStatus() != InvoiceStatus.PAID) {
                inv.setStatus(InvoiceStatus.PAID);
            }
            // The ledger already holds the credit (CHARGE_REVERSAL when the reversal / return was posted).
            audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "CREDIT_NOTE_ISSUED", "CreditNote",
                    n.getId(), inv.getPatientId(), n.getCreditNoteNumber() + " " + amount + " on " + inv.getInvoiceNumber() + ": " + reason);
            events.record(scope.tenantId(), scope.hospitalId(), a.getId(), "CREDIT_NOTE_ISSUED",
                    n.getCreditNoteNumber() + " on " + inv.getInvoiceNumber() + ": " + reason.trim(), amount, "CreditNote", n.getId());
            out.add(invoices.creditNoteView(n));
        }
        return out;
    }
}
