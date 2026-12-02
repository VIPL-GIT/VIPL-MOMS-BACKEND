package com.tattvamedha.moms.billing.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import com.tattvamedha.moms.common.selfservice.SelfServiceQueries;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * MOMS Patient app (read only). Limited to patients linked to the signed-in app account; only finished,
 * patient-appropriate data is returned (no internal notes, no unverified results).
 */
@RestController
public class PatientAppRecordsController {

    private final PatientSelfAccess access;
    private final JdbcTemplate jdbc;
    private final com.tattvamedha.moms.billing.service.FinancialDocumentService documents;

    public PatientAppRecordsController(PatientSelfAccess access, JdbcTemplate jdbc,
                                       com.tattvamedha.moms.billing.service.FinancialDocumentService documents) {
        this.access = access;
        this.jdbc = jdbc;
        this.documents = documents;
    }

    // ------------------------------------------------------------------ Phase 24: bills, statements and documents

    /** The patient's bills, one per visit, with what is still owed and any unused deposit. */
    @GetMapping("/api/v1/billing/me/accounts")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PageResponse<Map<String, Object>>> accounts(@RequestParam(required = false) UUID patientId,
                                                                   @RequestParam(defaultValue = "0") int page,
                                                                   @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(SelfServiceQueries.page(jdbc,
                "id, hospital_id, patient_id, account_number, account_type, status, opened_at, settled_at, payer_type, payer_name, "
                        + "(SELECT coalesce(sum(total_amount), 0) FROM invoices i WHERE i.account_id = billing_accounts.id AND i.status NOT IN ('DRAFT','CANCELLED')) AS invoiced, "
                        + "(SELECT coalesce(sum(balance_due), 0) FROM invoices i WHERE i.account_id = billing_accounts.id AND i.status IN ('ISSUED','PARTIALLY_PAID')) AS balance_due, "
                        + "(SELECT coalesce(sum(net_amount), 0) FROM charges c WHERE c.account_id = billing_accounts.id AND c.status = 'UNBILLED') AS not_yet_invoiced, "
                        + "(SELECT coalesce(sum(balance), 0) FROM deposits d WHERE d.account_id = billing_accounts.id AND d.status = 'ACTIVE') AS deposit_balance",
                "billing_accounts", "status <> 'MERGED'", access.select(patientId), "opened_at DESC, id", page, size));
    }

    /** Invoices, receipts, deposits, refunds and credit notes of one of the patient's bills (no internal notes). */
    @GetMapping("/api/v1/billing/me/accounts/{accountId}")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<Map<String, Object>> account(@PathVariable UUID accountId) {
        Owner o = owned("billing_accounts", accountId, "status <> 'MERGED'");
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("account", jdbc.queryForMap("""
                SELECT id, account_number AS "accountNumber", account_type AS "accountType", status, opened_at AS "openedAt",
                       settled_at AS "settledAt", payer_type AS "payerType", payer_name AS "payerName" FROM billing_accounts WHERE id = ?""", accountId));
        out.put("invoices", jdbc.queryForList("""
                SELECT id, invoice_number AS "invoiceNumber", status, issued_at AS "issuedAt", total_amount AS "total", payer_amount AS "payerShare",
                       patient_amount AS "patientShare", credit_amount AS "credits", paid_amount AS "paid", refunded_amount AS "refunded",
                       balance_due AS "balanceDue", final_bill AS "finalBill"
                FROM invoices WHERE account_id = ? AND status NOT IN ('DRAFT') ORDER BY issued_at""", accountId));
        out.put("receipts", jdbc.queryForList("""
                SELECT p.id, p.receipt_number AS "receiptNumber", p.amount, p.payment_mode AS "paymentMode", p.received_at AS "receivedAt", p.status
                FROM payments p WHERE p.account_id = ? ORDER BY p.received_at""", accountId));
        out.put("deposits", jdbc.queryForList("""
                SELECT id, deposit_number AS "depositNumber", amount, balance, refunded_amount AS "refunded", received_at AS "receivedAt", status
                FROM deposits WHERE account_id = ? ORDER BY received_at""", accountId));
        out.put("refunds", jdbc.queryForList("""
                SELECT refund_number AS "refundNumber", amount, status, paid_at AS "paidAt" FROM refunds WHERE account_id = ? AND status <> 'REJECTED'
                ORDER BY created_at""", accountId));
        out.put("creditNotes", jdbc.queryForList("""
                SELECT id, credit_note_number AS "creditNoteNumber", amount, reason, issued_at AS "issuedAt" FROM credit_notes WHERE account_id = ?
                ORDER BY issued_at""", accountId));
        out.put("notYetInvoiced", jdbc.queryForObject("SELECT coalesce(sum(net_amount), 0) FROM charges WHERE account_id = ? AND status = 'UNBILLED'",
                java.math.BigDecimal.class, accountId));
        out.put("patientId", o.patientId());
        return ApiResponse.ok(out);
    }

    @GetMapping("/api/v1/billing/me/invoices/{id}/pdf")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public org.springframework.http.ResponseEntity<byte[]> invoicePdf(@PathVariable UUID id) {
        Owner o = owned("invoices", id, "status NOT IN ('DRAFT')");
        return RevenueCycleController.pdf(documents.invoice(o.scope(), id));
    }

    @GetMapping("/api/v1/billing/me/payments/{id}/receipt.pdf")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public org.springframework.http.ResponseEntity<byte[]> receiptPdf(@PathVariable UUID id) {
        Owner o = owned("payments", id, "TRUE");
        return RevenueCycleController.pdf(documents.receipt(o.scope(), id));
    }

    @GetMapping("/api/v1/billing/me/deposits/{id}/receipt.pdf")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public org.springframework.http.ResponseEntity<byte[]> depositPdf(@PathVariable UUID id) {
        Owner o = owned("deposits", id, "TRUE");
        return RevenueCycleController.pdf(documents.depositReceipt(o.scope(), id));
    }

    @GetMapping("/api/v1/billing/me/accounts/{id}/statement.pdf")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public org.springframework.http.ResponseEntity<byte[]> statementPdf(@PathVariable UUID id) {
        Owner o = owned("billing_accounts", id, "status <> 'MERGED'");
        return RevenueCycleController.pdf(documents.interimStatement(o.scope(), id));
    }

    @GetMapping("/api/v1/billing/me/accounts/{id}/final-bill.pdf")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public org.springframework.http.ResponseEntity<byte[]> finalBillPdf(@PathVariable UUID id) {
        Owner o = owned("billing_accounts", id, "status = 'SETTLED'");
        return RevenueCycleController.pdf(documents.finalBill(o.scope(), id));
    }

    record Owner(UUID patientId, com.tattvamedha.moms.common.security.Scope scope) {
    }

    /** The record exists, matches {@code condition} and belongs to a patient linked to this app account; otherwise "not found". */
    private Owner owned(String table, UUID id, String condition) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT tenant_id, hospital_id, patient_id FROM " + table + " WHERE id = ? AND " + condition, id);
        if (rows.isEmpty() || access.links().stream().noneMatch(l -> l.patientId().equals(rows.get(0).get("patient_id"))
                && l.tenantId().equals(rows.get(0).get("tenant_id")))) {
            throw new ResourceNotFoundException("DOCUMENT_NOT_FOUND", "Not found.");
        }
        Map<String, Object> r = rows.get(0);
        return new Owner((UUID) r.get("patient_id"), new com.tattvamedha.moms.common.security.Scope((UUID) r.get("tenant_id"), (UUID) r.get("hospital_id"), null));
    }

    /** Issued invoices (drafts are not shown) with paid amount and balance. */
    @GetMapping("/api/v1/billing/me/invoices")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PageResponse<Map<String, Object>>> invoices(@RequestParam(required = false) UUID patientId,
                                                                   @RequestParam(defaultValue = "0") int page,
                                                                   @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(SelfServiceQueries.page(jdbc,
                "id, hospital_id, patient_id, invoice_number, invoice_type, status, total_amount, paid_amount, refunded_amount, "
                        + "balance_due, issued_at, due_date", "invoices", "status <> 'DRAFT'",
                access.select(patientId), "issued_at DESC NULLS LAST, id", page, size));
    }

    @GetMapping("/api/v1/billing/me/invoices/{invoiceId}/payments")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<List<Map<String, Object>>> payments(@PathVariable UUID invoiceId) {
        List<PatientSelfAccess.Link> links = access.links();
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT tenant_id, patient_id FROM invoices WHERE id = ? AND status <> 'DRAFT'", invoiceId);
        if (rows.isEmpty() || links.stream().noneMatch(l -> l.patientId().equals(rows.get(0).get("patient_id"))
                && l.tenantId().equals(rows.get(0).get("tenant_id")))) {
            throw new ResourceNotFoundException("INVOICE_NOT_FOUND", "Invoice not found.");
        }
        return ApiResponse.ok(jdbc.query("""
                SELECT receipt_number, amount, payment_mode, received_at, status FROM payments WHERE invoice_id = ? ORDER BY received_at""",
                (rs, i) -> {
                    // LinkedHashMap, not Map.of: a payment may have no mode or time yet, and Map.of rejects nulls.
                    Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("receiptNumber", rs.getString(1));
                    m.put("amount", rs.getBigDecimal(2));
                    m.put("paymentMode", rs.getString(3));
                    java.sql.Timestamp at = rs.getTimestamp(4);
                    m.put("receivedAt", at == null ? null : at.toInstant());
                    m.put("status", rs.getString(5));
                    return m;
                }, invoiceId));
    }
}
