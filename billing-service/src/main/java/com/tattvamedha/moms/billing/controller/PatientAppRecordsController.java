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

    public PatientAppRecordsController(PatientSelfAccess access, JdbcTemplate jdbc) {
        this.access = access;
        this.jdbc = jdbc;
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
