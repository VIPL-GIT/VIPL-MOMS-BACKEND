package com.tattvamedha.moms.billing.service;

import com.tattvamedha.moms.billing.entity.BillingAccount;
import com.tattvamedha.moms.billing.entity.BillingPolicy;
import com.tattvamedha.moms.billing.entity.CreditNote;
import com.tattvamedha.moms.billing.entity.Deposit;
import com.tattvamedha.moms.billing.entity.Invoice;
import com.tattvamedha.moms.billing.entity.InvoiceLine;
import com.tattvamedha.moms.billing.entity.Payment;
import com.tattvamedha.moms.billing.entity.enums.InvoiceStatus;
import com.tattvamedha.moms.billing.entity.enums.PaymentStatus;
import com.tattvamedha.moms.billing.repository.BillingAccountRepository;
import com.tattvamedha.moms.billing.repository.CreditNoteLineRepository;
import com.tattvamedha.moms.billing.repository.CreditNoteRepository;
import com.tattvamedha.moms.billing.repository.DepositRepository;
import com.tattvamedha.moms.billing.repository.InvoiceLineRepository;
import com.tattvamedha.moms.billing.repository.InvoiceRepository;
import com.tattvamedha.moms.billing.repository.PaymentRepository;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.pdf.PdfWriter;
import com.tattvamedha.moms.common.security.Scope;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 24: financial PDFs. Finalised documents (tax invoice / bill of supply, receipt, deposit receipt, credit note,
 * final bill) are rendered once from the financial records, stored in {@code financial_documents} (append-only, never
 * in a source folder or behind a public URL) and served byte-for-byte afterwards. A document whose record later changes
 * state (a reversed receipt, a cancelled invoice) gets a new version; the earlier one is kept. Interim statements and
 * drafts are rendered live, watermarked, and never stored.
 *
 * <p>Clinical documents (visit / discharge summaries) are separate and are not included here.
 */
@Service
@RequiredArgsConstructor
public class FinancialDocumentService {

    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH).withZone(ZONE);
    static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.ENGLISH).withZone(ZONE);
    static final ParameterizedTypeReference<Map<String, Object>> PLAIN = new ParameterizedTypeReference<>() { };

    private final JdbcTemplate jdbc;
    private final InvoiceRepository invoices;
    private final InvoiceLineRepository lines;
    private final PaymentRepository payments;
    private final DepositRepository deposits;
    private final CreditNoteRepository creditNotes;
    private final CreditNoteLineRepository creditNoteLines;
    private final BillingAccountRepository accounts;
    private final BillingPolicyService policies;
    private final InternalServiceClient client;

    public record Document(String fileName, byte[] content, String sha256, boolean stored, int version) {
    }

    // ------------------------------------------------------------------ stored documents

    @Transactional
    public Document invoice(Scope scope, UUID invoiceId) {
        Invoice inv = invoices.findByIdAndTenantIdAndHospitalId(invoiceId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice"));
        if (inv.getStatus() == InvoiceStatus.DRAFT) {
            byte[] pdf = renderInvoice(scope, inv, "DRAFT");
            return new Document(inv.getInvoiceNumber() + "-draft.pdf", pdf, sha(pdf), false, 0);
        }
        String state = inv.getStatus() == InvoiceStatus.CANCELLED ? "CANCELLED" : "ISSUED";
        return stored(scope, "TAX_INVOICE", inv.getId(), inv.getAccountId(), inv.getPatientId(), inv.getInvoiceNumber(), state,
                () -> renderInvoice(scope, inv, "CANCELLED".equals(state) ? "CANCELLED" : null));
    }

    @Transactional
    public Document receipt(Scope scope, UUID paymentId) {
        Payment p = payments.findByIdAndTenantIdAndHospitalId(paymentId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Payment"));
        String state = p.getStatus() == PaymentStatus.REVERSED ? "REVERSED" : "COMPLETED";
        return stored(scope, "RECEIPT", p.getId(), p.getAccountId(), p.getPatientId(), p.getReceiptNumber(), state,
                () -> renderReceipt(scope, p, "REVERSED".equals(state) ? "REVERSED" : null));
    }

    @Transactional
    public Document depositReceipt(Scope scope, UUID depositId) {
        Deposit d = deposits.findByIdAndTenantIdAndHospitalId(depositId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Advance deposit"));
        return stored(scope, "DEPOSIT_RECEIPT", d.getId(), d.getAccountId(), d.getPatientId(), d.getDepositNumber(), "RECEIVED",
                () -> renderDepositReceipt(scope, d));
    }

    @Transactional
    public Document creditNote(Scope scope, UUID creditNoteId) {
        CreditNote n = creditNotes.findByIdAndTenantIdAndHospitalId(creditNoteId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("CREDIT_NOTE_NOT_FOUND", "Credit note not found."));
        return stored(scope, "CREDIT_NOTE", n.getId(), n.getAccountId(), n.getPatientId(), n.getCreditNoteNumber(), "ISSUED",
                () -> renderCreditNote(scope, n));
    }

    /** Final bill of a settled account: version = settlement number (a reopened and re-settled account gets a new one). */
    @Transactional
    public Document finalBill(Scope scope, UUID accountId) {
        BillingAccount a = account(scope, accountId);
        if (!"SETTLED".equals(a.getStatus())) {
            throw new BusinessRuleException("ACCOUNT_NOT_SETTLED", "The final bill is available after the account is settled. Use the interim statement until then.");
        }
        return stored(scope, "FINAL_BILL", a.getId(), a.getId(), a.getPatientId(), a.getAccountNumber(), "SETTLED-" + a.getSettlementCount(),
                () -> renderStatement(scope, a, true));
    }

    /** Interim statement: live, watermarked, never stored. */
    @Transactional(readOnly = true)
    public Document interimStatement(Scope scope, UUID accountId) {
        BillingAccount a = account(scope, accountId);
        byte[] pdf = renderStatement(scope, a, false);
        return new Document(a.getAccountNumber() + "-interim-statement.pdf", pdf, sha(pdf), false, 0);
    }

    private BillingAccount account(Scope scope, UUID id) {
        return accounts.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("BILLING_ACCOUNT_NOT_FOUND", "Billing account not found."));
    }

    private Document stored(Scope scope, String type, UUID ref, UUID accountId, UUID patientId, String number, String state,
                            java.util.function.Supplier<byte[]> render) {
        var latest = jdbc.query("""
                SELECT document_version, state_tag, content, sha256 FROM financial_documents
                WHERE document_type = ? AND reference_id = ? AND tenant_id = ? AND hospital_id = ? ORDER BY document_version DESC LIMIT 1""",
                (rs, i) -> new Object[]{rs.getInt(1), rs.getString(2), rs.getBytes(3), rs.getString(4)}, type, ref, scope.tenantId(), scope.hospitalId());
        String file = number + (type.equals("FINAL_BILL") ? "-final-bill" : "") + ".pdf";
        if (!latest.isEmpty() && state.equals(latest.get(0)[1])) {
            return new Document(file, (byte[]) latest.get(0)[2], (String) latest.get(0)[3], true, (Integer) latest.get(0)[0]);
        }
        int version = latest.isEmpty() ? 1 : (Integer) latest.get(0)[0] + 1;
        byte[] pdf = render.get();
        String hash = sha(pdf);
        jdbc.update("""
                INSERT INTO financial_documents (id, tenant_id, hospital_id, account_id, patient_id, document_type, reference_id,
                       document_version, document_number, state_tag, sha256, byte_size, content, generated_by, generated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (document_type, reference_id, document_version) DO NOTHING""",
                UUID.randomUUID(), scope.tenantId(), scope.hospitalId(), accountId, patientId, type, ref, version, number, state, hash,
                pdf.length, pdf, scope.actor() == null ? null : scope.actor().userId(), Timestamp.from(Instant.now()));
        // Two first requests at once: serve whichever copy was stored.
        var row = jdbc.query("SELECT content, sha256 FROM financial_documents WHERE document_type = ? AND reference_id = ? AND document_version = ?",
                (rs, i) -> new Object[]{rs.getBytes(1), rs.getString(2)}, type, ref, version);
        return new Document(file, (byte[]) row.get(0)[0], (String) row.get(0)[1], true, version);
    }

    /** Stored documents of an account (for the documents list). */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listForAccount(Scope scope, UUID accountId) {
        return jdbc.queryForList("""
                SELECT document_type AS "documentType", reference_id AS "referenceId", document_version AS "version",
                       document_number AS "documentNumber", state_tag AS "state", sha256, byte_size AS "byteSize", generated_at AS "generatedAt"
                FROM financial_documents WHERE account_id = ? AND tenant_id = ? AND hospital_id = ? ORDER BY generated_at""",
                accountId, scope.tenantId(), scope.hospitalId());
    }

    // ------------------------------------------------------------------ rendering

    record Header(String name, List<String> lines, String gstin) {
    }

    private Header header(Scope scope) {
        Map<String, Object> h;
        try {
            h = client.getOptional("hospital-service", "/api/v1/internal/hospitals/" + scope.hospitalId() + "/document-header",
                    scope.tenantId(), scope.hospitalId(), PLAIN).orElse(Map.of());
        } catch (RuntimeException e) {
            h = Map.of();
        }
        BillingPolicy p = policies.effective(scope.tenantId(), scope.hospitalId());
        String name = str(h.get("legalName")) != null ? str(h.get("legalName")) : str(h.get("hospitalName")) != null ? str(h.get("hospitalName")) : "Hospital";
        List<String> lines = new ArrayList<>();
        String address = join(", ", str(h.get("addressLine1")), str(h.get("addressLine2")), str(h.get("city")), str(h.get("state")), str(h.get("postalCode")));
        if (!address.isEmpty()) {
            lines.add(address);
        }
        String contact = join("  |  ", str(h.get("phone")) == null ? null : "Phone " + str(h.get("phone")), str(h.get("email")));
        if (!contact.isEmpty()) {
            lines.add(contact);
        }
        lines.add("GSTIN: " + (p.getGstin() == null ? "not configured" : p.getGstin())
                + (str(h.get("registrationNumber")) == null ? "" : "   Registration: " + str(h.get("registrationNumber"))));
        return new Header(name, lines, p.getGstin());
    }

    private PdfWriter writer(Header h, String right) {
        return new PdfWriter(h.name(), right, (page, pages) -> "Computer-generated document. Amounts in Indian Rupees (Rs.).");
    }

    byte[] renderInvoice(Scope scope, Invoice inv, String watermark) {
        Header h = header(scope);
        List<InvoiceLine> ls = lines.findByInvoice_IdOrderByCreatedAtAsc(inv.getId()).stream().filter(InvoiceLine::isActive).toList();
        boolean taxable = inv.getTaxAmount().signum() > 0;
        // A bill with only exempt supplies is a bill of supply; with any taxable line it is a tax invoice.
        String title = (inv.isFinalBill() ? "Final " : "") + (taxable ? "Tax Invoice" : "Invoice - Bill of Supply");
        PdfWriter w = writer(h, inv.getInvoiceNumber() + "  " + inv.getPatientName());
        if (watermark != null) {
            w.watermark(watermark);
        }
        w.letterhead(null, h.name(), h.lines(), title, inv.getInvoiceNumber());
        BillingAccount a = inv.getAccountId() == null ? null : accounts.findById(inv.getAccountId()).orElse(null);
        List<String[]> kv = new ArrayList<>();
        kv.add(new String[]{"Patient", inv.getPatientName()});
        kv.add(new String[]{"UHID", nz(inv.getPatientUhid())});
        kv.add(new String[]{"Invoice date", inv.getIssuedAt() == null ? "Not issued" : DATE.format(inv.getIssuedAt())});
        kv.add(new String[]{"Visit", a == null ? inv.getInvoiceType().name() : visit(a)});
        kv.add(new String[]{"Payer", inv.getPayerType().name().replace('_', ' ') + (a != null && a.getPayerName() != null ? " - " + a.getPayerName() : "")});
        if (a != null && a.getPayerPolicyNumber() != null) {
            kv.add(new String[]{"Policy / pre-auth", a.getPayerPolicyNumber() + (a.getPayerPreauthNumber() == null ? "" : " / " + a.getPayerPreauthNumber())});
        }
        w.keyValues(kv, 2);
        w.heading("Items", 60);
        List<String[]> rows = new ArrayList<>();
        int n = 1;
        for (InvoiceLine l : ls) {
            rows.add(new String[]{String.valueOf(n++), l.getDescription(), nz(l.getHsnSacCode()), qty(l.getQuantity()), money(l.getUnitPrice()),
                    l.getDiscountAmount().signum() == 0 ? "-" : money(l.getDiscountAmount()),
                    l.getTaxPercent().signum() == 0 ? "Exempt/Nil" : pct(l.getTaxPercent()) + " " + money(InvoiceService.finalTax(l)),
                    money(InvoiceService.finalNet(l))});
        }
        w.table(new String[]{"#", "Description", "HSN/SAC", "Qty", "Rate", "Discount", "GST", "Amount"},
                new float[]{0.04f, 0.36f, 0.09f, 0.07f, 0.11f, 0.1f, 0.12f, 0.11f}, rows,
                new boolean[]{false, false, false, true, true, true, true, true});
        List<String[]> totals = new ArrayList<>();
        totals.add(new String[]{"Taxable value before discount", money(inv.getSubtotal())});
        if (inv.getDiscountAmount().signum() > 0) {
            totals.add(new String[]{"Discount" + (inv.getDiscountReason() == null ? "" : " (" + inv.getDiscountReason() + ")"), "- " + money(inv.getDiscountAmount())});
        }
        if (taxable) {
            totals.add(new String[]{"CGST", money(inv.getCgstAmount())});
            totals.add(new String[]{"SGST", money(inv.getSgstAmount())});
        }
        totals.add(new String[]{"Invoice total", money(inv.getTotalAmount())});
        if (inv.getPayerAmount().signum() > 0) {
            totals.add(new String[]{"Payer's share (claimed from " + inv.getPayerType().name().replace('_', ' ').toLowerCase(Locale.ROOT) + ")", money(inv.getPayerAmount())});
            totals.add(new String[]{"Patient's share", money(inv.getPatientAmount())});
        }
        if (inv.getCreditAmount().signum() > 0) {
            totals.add(new String[]{"Credit notes", "- " + money(inv.getCreditAmount())});
        }
        totals.add(new String[]{"Paid by patient", money(inv.getPaidAmount())});
        if (inv.getRefundedAmount().signum() > 0) {
            totals.add(new String[]{"Refunded", money(inv.getRefundedAmount())});
        }
        totals.add(new String[]{"Balance due from patient", money(inv.getBalanceDue())});
        w.heading("Summary", 80);
        w.table(new String[]{"", "Rs."}, new float[]{0.75f, 0.25f}, totals, new boolean[]{false, true});
        var pays = payments.findByInvoice_IdOrderByReceivedAtAsc(inv.getId());
        if (!pays.isEmpty()) {
            w.heading("Payments", 50);
            List<String[]> pr = new ArrayList<>();
            for (Payment p : pays) {
                pr.add(new String[]{p.getReceiptNumber(), DATE_TIME.format(p.getReceivedAt()), mode(p), p.getStatus().name(), money(p.getAmount())});
            }
            w.table(new String[]{"Receipt", "Date", "Mode", "Status", "Amount"}, new float[]{0.2f, 0.24f, 0.26f, 0.13f, 0.17f}, pr,
                    new boolean[]{false, false, false, false, true});
        }
        if (!taxable) {
            w.notice("Health care services by a clinical establishment are exempt from GST; this is a bill of supply. Tax treatment is "
                    + "configured by the hospital and should be confirmed by its tax advisor.");
        }
        footerNotes(w);
        return w.toBytes();
    }

    byte[] renderReceipt(Scope scope, Payment p, String watermark) {
        Header h = header(scope);
        Invoice inv = p.getInvoice();
        PdfWriter w = writer(h, p.getReceiptNumber());
        if (watermark != null) {
            w.watermark(watermark);
        }
        w.letterhead(null, h.name(), h.lines(), "Payment Receipt", p.getReceiptNumber());
        List<String[]> kv = new ArrayList<>();
        kv.add(new String[]{"Received from", inv.getPatientName()});
        kv.add(new String[]{"UHID", nz(inv.getPatientUhid())});
        kv.add(new String[]{"Date and time", DATE_TIME.format(p.getReceivedAt())});
        kv.add(new String[]{"Against invoice", inv.getInvoiceNumber()});
        kv.add(new String[]{"Amount received", "Rs. " + money(p.getAmount())});
        kv.add(new String[]{"Mode", mode(p)});
        kv.add(new String[]{"Cashier", nz(cashier(p.getReceivedBy()))});
        kv.add(new String[]{"Balance after this payment", "Rs. " + money(inv.getBalanceDue())});
        w.keyValues(kv, 2);
        if ("PENDING".equals(p.getReconciliationStatus())) {
            w.notice("The reference above was entered by the cashier and has not yet been reconciled with the bank or gateway statement.");
        } else if ("DISPUTED".equals(p.getReconciliationStatus())) {
            w.notice("This payment reference could not be matched with the bank or gateway statement.");
        }
        if (p.getStatus() == PaymentStatus.REVERSED) {
            w.notice("This payment was reversed: " + nz(p.getReversalReason()));
        }
        footerNotes(w);
        return w.toBytes();
    }

    byte[] renderDepositReceipt(Scope scope, Deposit d) {
        Header h = header(scope);
        PdfWriter w = writer(h, d.getDepositNumber());
        w.letterhead(null, h.name(), h.lines(), "Advance Deposit Receipt", d.getDepositNumber());
        BillingAccount a = d.getAccountId() == null ? null : accounts.findById(d.getAccountId()).orElse(null);
        List<String[]> kv = new ArrayList<>();
        kv.add(new String[]{"Received from", d.getPatientName()});
        kv.add(new String[]{"For", a == null ? "Patient advance" : visit(a)});
        kv.add(new String[]{"Date and time", DATE_TIME.format(d.getReceivedAt())});
        kv.add(new String[]{"Amount", "Rs. " + money(d.getAmount())});
        kv.add(new String[]{"Mode", d.getPaymentMode().name().replace('_', ' ') + (d.getTransactionReference() == null ? "" : " (ref " + d.getTransactionReference() + ")")});
        kv.add(new String[]{"Received by", nz(cashier(d.getReceivedBy()))});
        w.keyValues(kv, 2);
        w.paragraph("This advance is held against the hospital bill. It is not revenue until applied to an invoice; any unused "
                + "balance is refundable under the hospital's refund policy.");
        if ("PENDING".equals(d.getReconciliationStatus())) {
            w.notice("The reference above has not yet been reconciled with the bank or gateway statement.");
        }
        footerNotes(w);
        return w.toBytes();
    }

    byte[] renderCreditNote(Scope scope, CreditNote n) {
        Header h = header(scope);
        Invoice inv = invoices.findById(n.getInvoiceId()).orElseThrow();
        PdfWriter w = writer(h, n.getCreditNoteNumber());
        w.letterhead(null, h.name(), h.lines(), "Credit Note", n.getCreditNoteNumber());
        w.keyValues(List.of(new String[]{"Patient", inv.getPatientName()}, new String[]{"UHID", nz(inv.getPatientUhid())},
                new String[]{"Against invoice", inv.getInvoiceNumber() + " of " + (inv.getIssuedAt() == null ? "-" : DATE.format(inv.getIssuedAt()))},
                new String[]{"Date", DATE.format(n.getIssuedAt())}, new String[]{"Reason", n.getReason()},
                new String[]{"Issued by", nz(n.getIssuedByName())}), 2);
        List<String[]> rows = new ArrayList<>();
        for (var l : creditNoteLines.findByCreditNoteIdOrderByCreatedAtAsc(n.getId())) {
            rows.add(new String[]{l.getDescription(), money(l.getAmount())});
        }
        rows.add(new String[]{"Total credit", money(n.getAmount())});
        w.table(new String[]{"Credited item", "Amount"}, new float[]{0.78f, 0.22f}, rows, new boolean[]{false, true});
        w.paragraph("The original invoice is unchanged. This credit reduces the amount payable on it; anything already paid beyond the "
                + "reduced amount is refundable.");
        footerNotes(w);
        return w.toBytes();
    }

    /** Interim statement (watermarked, not a tax invoice) or the final bill of a settled account. */
    byte[] renderStatement(Scope scope, BillingAccount a, boolean finalBill) {
        Header h = header(scope);
        PdfWriter w = writer(h, a.getAccountNumber() + "  " + a.getPatientName());
        if (!finalBill) {
            w.watermark("INTERIM");
        }
        w.letterhead(null, h.name(), h.lines(), finalBill ? "Final Hospital Bill" : "Interim Statement - not a tax invoice", a.getAccountNumber());
        w.keyValues(List.of(new String[]{"Patient", a.getPatientName()}, new String[]{"UHID", nz(a.getPatientUhid())},
                new String[]{"Visit", visit(a)}, new String[]{"Payer", a.getPayerType().replace('_', ' ') + (a.getPayerName() == null ? "" : " - " + a.getPayerName())},
                new String[]{finalBill ? "Settled" : "As of", finalBill ? DATE_TIME.format(a.getSettledAt()) : DATE_TIME.format(Instant.now())},
                new String[]{"Room charges up to", a.getRoomChargesThrough() == null ? (finalBill ? "-" : "now (still accruing)") : DATE_TIME.format(a.getRoomChargesThrough())}), 2);
        var rows = jdbc.query("""
                SELECT c.charge_category, c.description, c.quantity, c.unit_price, c.net_amount, c.status, coalesce(c.period_start, c.charged_at)
                FROM charges c WHERE c.account_id = ? AND c.status IN ('UNBILLED','BILLED') ORDER BY coalesce(c.period_start, c.charged_at), c.created_at""",
                (rs, i) -> new String[]{DATE.format(rs.getTimestamp(7).toInstant()), rs.getString(2), qty(rs.getBigDecimal(3)),
                        money(rs.getBigDecimal(4)), money(rs.getBigDecimal(5)), "UNBILLED".equals(rs.getString(6)) ? "Not invoiced" : "Invoiced"},
                a.getId());
        w.heading("Charges", 60);
        w.table(new String[]{"Date", "Description", "Qty", "Rate", "Amount", "Status"}, new float[]{0.12f, 0.44f, 0.07f, 0.12f, 0.12f, 0.13f},
                rows, new boolean[]{false, false, true, true, true, false});
        var t = jdbc.queryForMap("""
                SELECT
                  coalesce((SELECT sum(net_amount) FROM charges WHERE account_id = ? AND status IN ('UNBILLED','BILLED')), 0) AS charges,
                  coalesce((SELECT sum(net_amount) FROM charges WHERE account_id = ? AND status = 'UNBILLED'), 0) AS unbilled,
                  coalesce((SELECT sum(discount_amount) FROM invoices WHERE account_id = ? AND status NOT IN ('DRAFT','CANCELLED')), 0) AS discounts,
                  coalesce((SELECT sum(payer_amount) FROM invoices WHERE account_id = ? AND status NOT IN ('DRAFT','CANCELLED')), 0) AS payer,
                  coalesce((SELECT sum(payer_settled_amount) FROM invoices WHERE account_id = ? AND status NOT IN ('DRAFT','CANCELLED')), 0) AS payer_settled,
                  coalesce((SELECT sum(credit_amount) FROM invoices WHERE account_id = ? AND status NOT IN ('DRAFT','CANCELLED')), 0) AS credits,
                  coalesce((SELECT sum(amount) FROM payments WHERE account_id = ? AND status = 'COMPLETED' AND payment_mode <> 'DEPOSIT'), 0) AS paid,
                  coalesce((SELECT sum(amount) FROM payments WHERE account_id = ? AND status = 'COMPLETED' AND payment_mode = 'DEPOSIT'), 0) AS from_deposit,
                  coalesce((SELECT sum(amount) FROM deposits WHERE account_id = ?), 0) AS deposits,
                  coalesce((SELECT sum(balance) FROM deposits WHERE account_id = ? AND status = 'ACTIVE'), 0) AS deposit_balance,
                  coalesce((SELECT sum(amount) FROM refunds WHERE account_id = ? AND status = 'PAID'), 0) AS refunded,
                  coalesce((SELECT sum(balance_due) FROM invoices WHERE account_id = ? AND status IN ('ISSUED','PARTIALLY_PAID')), 0) AS due
                """, a.getId(), a.getId(), a.getId(), a.getId(), a.getId(), a.getId(), a.getId(), a.getId(), a.getId(), a.getId(), a.getId(), a.getId());
        List<String[]> sum = new ArrayList<>();
        sum.add(new String[]{"Total charges (after returns and reversals)", money(dec(t.get("charges")))});
        sum.add(new String[]{"Discounts", "- " + money(dec(t.get("discounts")))});
        sum.add(new String[]{"Credit notes", "- " + money(dec(t.get("credits")))});
        sum.add(new String[]{"Payer's share" + (a.getPayerName() == null ? "" : " (" + a.getPayerName() + ")"), money(dec(t.get("payer")))});
        sum.add(new String[]{"   of which received from payer", money(dec(t.get("payer_settled")))});
        sum.add(new String[]{"Advance deposits received", money(dec(t.get("deposits")))});
        sum.add(new String[]{"   applied to bills", money(dec(t.get("from_deposit")))});
        sum.add(new String[]{"Other payments by patient", money(dec(t.get("paid")))});
        sum.add(new String[]{"Refunds paid", money(dec(t.get("refunded")))});
        sum.add(new String[]{"Not yet invoiced", money(dec(t.get("unbilled")))});
        BigDecimal due = dec(t.get("due")).add(dec(t.get("unbilled")).max(BigDecimal.ZERO));
        BigDecimal net = due.subtract(dec(t.get("deposit_balance")));
        sum.add(new String[]{"Unused deposit", money(dec(t.get("deposit_balance")))});
        sum.add(new String[]{net.signum() >= 0 ? "Amount payable by patient" : "Refundable to patient", money(net.abs())});
        w.heading("Financial summary", 120);
        w.table(new String[]{"", "Rs."}, new float[]{0.75f, 0.25f}, sum, new boolean[]{false, true});
        if (!finalBill) {
            w.notice("Interim statement for information. It is not a tax invoice; charges may still be added until the account is settled.");
        } else {
            w.paragraph("Settled by " + nz(a.getSettledByName()) + (a.getSettlementNote() == null ? "." : ". Note: " + a.getSettlementNote()));
        }
        footerNotes(w);
        return w.toBytes();
    }

    private void footerNotes(PdfWriter w) {
        if (w.hasUnprintableText()) {
            w.notice("Some text is in a script the fonts installed on this server cannot print; it is shown as " + PdfWriter.UNPRINTABLE
                    + ". The billing record holds the original text.");
        }
    }

    private String cashier(UUID userId) {
        if (userId == null) {
            return null;
        }
        var names = jdbc.queryForList("SELECT DISTINCT actor_name FROM billing_account_events WHERE actor_id = ? LIMIT 1", String.class, userId);
        return names.isEmpty() ? "Billing desk" : names.get(0);
    }

    static String visit(BillingAccount a) {
        return switch (a.getAccountType()) {
            case "IPD" -> "Inpatient admission";
            case "WALK_IN" -> "Counter sale";
            default -> "Outpatient visit";
        } + ", opened " + DATE.format(a.getOpenedAt());
    }

    static String mode(Payment p) {
        return p.getPaymentMode().name().replace('_', ' ') + (p.getTransactionReference() == null ? "" : " (ref " + p.getTransactionReference() + ")");
    }

    static String money(BigDecimal v) {
        NumberFormat f = NumberFormat.getNumberInstance(Locale.forLanguageTag("en-IN"));
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return f.format(v == null ? BigDecimal.ZERO : v.setScale(2, RoundingMode.HALF_UP));
    }

    static String qty(BigDecimal q) {
        return q == null ? "" : q.stripTrailingZeros().toPlainString();
    }

    static String pct(BigDecimal p) {
        return p.stripTrailingZeros().toPlainString() + "%";
    }

    static BigDecimal dec(Object o) {
        return o == null ? BigDecimal.ZERO : (BigDecimal) o;
    }

    static String str(Object o) {
        return o == null || String.valueOf(o).isBlank() ? null : String.valueOf(o);
    }

    static String nz(String s) {
        return s == null ? "-" : s;
    }

    static String join(String sep, String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.isBlank()) {
                if (b.length() > 0) {
                    b.append(sep);
                }
                b.append(p);
            }
        }
        return b.toString();
    }

    static String sha(byte[] b) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
