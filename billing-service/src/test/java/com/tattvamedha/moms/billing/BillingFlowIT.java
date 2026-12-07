package com.tattvamedha.moms.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Flow I against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class BillingFlowIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID PATIENT = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @org.springframework.test.context.bean.override.mockito.MockitoBean com.tattvamedha.moms.common.files.FileReferenceClient files;

    static JwtRequestPostProcessor cashier(UUID user, String... extra) {
        String[] base = {"billing.read", "billing.invoice.create", "billing.discount.apply", "billing.payment.collect", "billing.refund.initiate"};
        String[] all = Arrays.copyOf(base, base.length + extra.length);
        System.arraycopy(extra, 0, all, base.length, extra.length);
        return jwt().jwt(j -> j.subject(user.toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("username", "cashier"))
                .authorities(Arrays.stream(all).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service")));
    }

    private void charge(String key, String sourceType, UUID sourceId, String category, String qty, String price, String tax) throws Exception {
        charge(key, sourceType, sourceId, category, qty, price, tax, null);
    }

    private void charge(String key, String sourceType, UUID sourceId, String category, String qty, String price, String tax,
                        UUID encounter) throws Exception {
        mvc.perform(post("/api/v1/billing/internal/charges").with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"idempotencyKey":"%s","patientId":"%s","patientName":"Ravi Teja","patientUhid":"UHID-2026-000123",
                                 "encounterId":%s,"sourceService":"test","sourceType":"%s","sourceId":"%s","description":"%s item","chargeCategory":"%s",
                                 "quantity":%s,"unitPrice":%s,"taxPercent":%s,"discountAllowed":true}"""
                                .formatted(key, PATIENT, encounter == null ? "null" : "\"" + encounter + "\"", sourceType, sourceId, category,
                                        category, qty, price, tax)))
                .andExpect(status().isOk());
    }

    private void chargeFor(UUID patient, UUID encounter, String sourceType, UUID sourceId, String price) throws Exception {
        mvc.perform(post("/api/v1/billing/internal/charges").with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"idempotencyKey":"charge:%s:%s","patientId":"%s","patientName":"Test Patient",
                                 "encounterId":%s,"sourceService":"test","sourceType":"%s","sourceId":"%s","description":"%s item",
                                 "chargeCategory":"%s","quantity":1,"unitPrice":%s,"taxPercent":0,"discountAllowed":true}"""
                                .formatted(sourceType, sourceId, patient, encounter == null ? "null" : "\"" + encounter + "\"",
                                        sourceType, sourceId, sourceType, sourceType, price)))
                .andExpect(status().isOk());
    }

    private void link(UUID appointment, UUID encounter, int expectedLinked) throws Exception {
        mvc.perform(post("/api/v1/billing/internal/charges/encounter-links").with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceType\":\"APPOINTMENT\",\"sourceId\":\"%s\",\"encounterId\":\"%s\"}".formatted(appointment, encounter)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(expectedLinked));
    }

    /** Phase 14: the consultation fee is charged at booking, before the encounter exists; the visit invoice must still include it. */
    @Test
    void encounterInvoiceIncludesConsultationChargedAtBooking() throws Exception {
        UUID patient = UUID.randomUUID();
        UUID appointment = UUID.randomUUID();
        UUID encounter = UUID.randomUUID();
        chargeFor(patient, null, "APPOINTMENT", appointment, "500.00");
        chargeFor(patient, encounter, "CLINICAL_ORDER", UUID.randomUUID(), "350.00");

        link(appointment, encounter, 1);
        link(appointment, encounter, 0);              // redelivery changes nothing
        link(appointment, UUID.randomUUID(), 0);      // a charge is never moved to another visit

        mvc.perform(post("/api/v1/billing/invoices").with(cashier(UUID.randomUUID())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"%s\",\"encounterId\":\"%s\",\"invoiceType\":\"OPD\"}".formatted(patient, encounter)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.lines.length()").value(2))
                .andExpect(jsonPath("$.data.invoice.totalAmount").value(850.00));
    }

    @Test
    void chargesInvoicePaymentsLedgerAndRefund() throws Exception {
        UUID consult = UUID.randomUUID();
        UUID lab = UUID.randomUUID();
        UUID rx = UUID.randomUUID();
        charge("charge:APPOINTMENT:" + consult, "APPOINTMENT", consult, "CONSULTATION", "1", "500.00", "0");
        charge("charge:APPOINTMENT:" + consult, "APPOINTMENT", consult, "CONSULTATION", "1", "500.00", "0"); // redelivery
        // Phase 24: one visit = one account. The encounter opens for the appointment, and the order and the dispense
        // belong to that encounter, so all three are on the same account.
        UUID visit = UUID.randomUUID();
        mvc.perform(post("/api/v1/billing/internal/charges/encounter-links").with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceType\":\"APPOINTMENT\",\"sourceId\":\"%s\",\"encounterId\":\"%s\"}".formatted(consult, visit)))
                .andExpect(status().isOk());
        charge("charge:CLINICAL_ORDER:" + lab, "CLINICAL_ORDER", lab, "LAB", "1", "350.00", "18", visit);
        charge("charge:DISPENSE_LINE:" + rx, "DISPENSE_LINE", rx, "PHARMACY", "10", "2.24", "12", visit); // MRP-inclusive
        assertThat(jdbc.queryForObject("select count(distinct account_id) from charges where patient_id = ?", Integer.class, PATIENT)).isEqualTo(1);

        assertThat(jdbc.queryForObject("select count(*) from charges where patient_id = ?", Integer.class, PATIENT)).isEqualTo(3);
        // Lab: 350 + 18% GST = 413.00. Pharmacy: 22.40 GST-inclusive -> taxable 20.00 + 2.40 tax, net 22.40.
        assertThat(jdbc.queryForObject("select net_amount from charges where source_id = ?", BigDecimal.class, lab)).isEqualByComparingTo("413.00");
        assertThat(jdbc.queryForObject("select tax_amount from charges where source_id = ?", BigDecimal.class, rx)).isEqualByComparingTo("2.40");
        assertThat(jdbc.queryForObject("select net_amount from charges where source_id = ?", BigDecimal.class, rx)).isEqualByComparingTo("22.40");

        // Cancelled lab order: unbilled charge voided, never reaches an invoice.
        mvc.perform(post("/api/v1/billing/internal/charges/cancellations").with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceType\":\"CLINICAL_ORDER\",\"sourceId\":\"%s\",\"reason\":\"Order cancelled\"}".formatted(lab)))
                .andExpect(status().isOk());

        UUID cashierA = UUID.randomUUID();
        var inv = mvc.perform(post("/api/v1/billing/invoices").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"%s\",\"invoiceType\":\"OPD\"}".formatted(PATIENT)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.lines.length()").value(2))
                .andExpect(jsonPath("$.data.invoice.totalAmount").value(522.40))
                .andReturn();
        String invoiceId = JsonPath.read(inv.getResponse().getContentAsString(), "$.data.invoice.id");

        // Nothing left to bill -> second invoice refused (no duplicate billing).
        mvc.perform(post("/api/v1/billing/invoices").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"%s\",\"invoiceType\":\"OPD\"}".formatted(PATIENT)))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("NOTHING_TO_BILL"));

        // 20% discount needs supervisor approval; 22.40 (4.3%) does not.
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/discount").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":104.48,\"reason\":\"Staff family\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("DISCOUNT_APPROVAL_REQUIRED"));
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/discount").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":22.40,\"reason\":\"Rounding courtesy\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.invoice.totalAmount").value(500.00));

        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100,\"paymentMode\":\"CASH\"}").header("Idempotency-Key", "pay-1"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVOICE_NOT_ISSUED"));
        // Phase 17: supporting documents on the draft can be attached and removed; after issue they are permanent.
        UUID quote = UUID.randomUUID();
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/attachments").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fileId\":\"" + quote + "\"}")).andExpect(status().isOk());
        org.mockito.Mockito.verify(files).attach(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(quote),
                org.mockito.ArgumentMatchers.eq("BILLING_ATTACHMENT"), org.mockito.ArgumentMatchers.eq(UUID.fromString(invoiceId)));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/billing/invoices/" + invoiceId + "/attachments/" + quote)
                        .with(cashier(cashierA))).andExpect(status().isOk());
        UUID receipt = UUID.randomUUID();
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/attachments").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fileId\":\"" + receipt + "\"}")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/attachments")
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                                .claim("hospitalId", HOSPITAL.toString())).authorities(new SimpleGrantedAuthority("billing.read")))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/issue").with(cashier(cashierA))).andExpect(status().isOk());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/billing/invoices/" + invoiceId + "/attachments/" + receipt)
                        .with(cashier(cashierA))).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("""
                select count(*) from outbox_events where event_type = 'NOTIFICATION_PAYMENT_RECEIPT'
                  and payload->>'idempotencyKey' = ?""", Integer.class, "invoice-issued:" + invoiceId)).isEqualTo(1);

        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100,\"paymentMode\":\"CASH\"}"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
        var p1 = mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":200,\"paymentMode\":\"UPI\",\"transactionReference\":\"UPI123\"}").header("Idempotency-Key", "pay-1"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.invoice.status").value("PARTIALLY_PAID")).andReturn();
        // Double-click / network retry with the same key: no second payment.
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":200,\"paymentMode\":\"UPI\",\"transactionReference\":\"UPI123\"}").header("Idempotency-Key", "pay-1"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.payments.length()").value(1));
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":301,\"paymentMode\":\"CASH\"}").header("Idempotency-Key", "pay-2"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("PAYMENT_EXCEEDS_BALANCE"));
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":300,\"paymentMode\":\"CASH\"}").header("Idempotency-Key", "pay-3"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.invoice.status").value("PAID"))
                .andExpect(jsonPath("$.data.invoice.balanceDue").value(0));
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1,\"paymentMode\":\"CASH\"}").header("Idempotency-Key", "pay-4"))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("INVOICE_ALREADY_PAID"))
                .andExpect(jsonPath("$.message").value("This invoice has already been paid."));

        // Ledger: what the patient owes nets to zero once settled.
        BigDecimal net = jdbc.queryForObject("select sum(debit) - sum(credit) from ledger_entries where patient_id = ?", BigDecimal.class, PATIENT);
        assertThat(net).isEqualByComparingTo("0");
        assertThatThrownBy(() -> jdbc.update("update ledger_entries set debit = 0 where patient_id = ?", PATIENT))
                .hasMessageContaining("append-only");

        // Refund: requester cannot approve their own refund.
        String paymentId = JsonPath.read(p1.getResponse().getContentAsString(), "$.data.payments[0].id");
        var refund = mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/refunds").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":\"%s\",\"amount\":50,\"refundMode\":\"UPI\",\"reason\":\"Test not performed\"}".formatted(paymentId)))
                .andExpect(status().isCreated()).andReturn();
        String refundId = JsonPath.read(refund.getResponse().getContentAsString(), "$.data.id");
        mvc.perform(get("/api/v1/billing/refunds").param("status", "REQUESTED").param("invoiceId", invoiceId).with(cashier(UUID.randomUUID(), "billing.refund.approve")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].id").value(refundId));
        mvc.perform(post("/api/v1/billing/refunds/" + refundId + "/approve").with(cashier(cashierA, "billing.refund.approve")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL_NOT_ALLOWED"));
        mvc.perform(post("/api/v1/billing/refunds/" + refundId + "/approve").with(cashier(UUID.randomUUID(), "billing.refund.approve")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));

        // Hospital setting: one-person approval for refunds. Default is two people; only the setting permission
        // may change it, with a reason; then the requester may approve their own refund, and it is audited.
        String setting = "/api/v1/billing/settings/second-person/refund";
        mvc.perform(get(setting).with(cashier(cashierA))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.secondPersonRequired").value(true)).andExpect(jsonPath("$.data.configured").value(false));
        mvc.perform(put(setting).with(cashier(cashierA, "billing.refund.approve")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"secondPersonRequired\":false,\"reason\":\"Single cashier at night\"}"))
                .andExpect(status().isForbidden());
        JwtRequestPostProcessor admin = cashier(UUID.randomUUID(), "hospital.report-verification.manage");
        mvc.perform(put(setting).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"secondPersonRequired\":false,\"reason\":\"x\"}"))
                .andExpect(status().is4xxClientError());
        mvc.perform(put("/api/v1/billing/settings/second-person/unknown").with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"secondPersonRequired\":false,\"reason\":\"Single cashier at night\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(put(setting).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"secondPersonRequired\":false,\"reason\":\"Single cashier at night\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.secondPersonRequired").value(false))
                .andExpect(jsonPath("$.data.configured").value(true)).andExpect(jsonPath("$.data.reason").value("Single cashier at night"));
        // Discounts keep their own setting (still two people).
        mvc.perform(get("/api/v1/billing/settings/second-person/discount").with(cashier(cashierA)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.secondPersonRequired").value(true));
        var refund2 = mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/refunds").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":\"%s\",\"amount\":20,\"refundMode\":\"UPI\",\"reason\":\"Duplicate charge\"}".formatted(paymentId)))
                .andExpect(status().isCreated()).andReturn();
        String refund2Id = JsonPath.read(refund2.getResponse().getContentAsString(), "$.data.id");
        mvc.perform(post("/api/v1/billing/refunds/" + refund2Id + "/approve").with(cashier(cashierA, "billing.refund.approve")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%REPORT_VERIFICATION_SETTING_CHANGED%' "
                + "and payload::text like '%REFUND: two people -> one person%'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%REFUND_APPROVED%' "
                + "and payload::text like '%same person%'", Integer.class)).isEqualTo(1);
        // Back to two people: self-approval is refused again.
        mvc.perform(put(setting).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"secondPersonRequired\":true,\"reason\":\"Second cashier joined\"}"))
                .andExpect(status().isOk());
        var refund3 = mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/refunds").with(cashier(cashierA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentId\":\"%s\",\"amount\":10,\"refundMode\":\"UPI\",\"reason\":\"Rounding\"}".formatted(paymentId)))
                .andExpect(status().isCreated()).andReturn();
        mvc.perform(post("/api/v1/billing/refunds/" + JsonPath.read(refund3.getResponse().getContentAsString(), "$.data.id") + "/approve")
                        .with(cashier(cashierA, "billing.refund.approve")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL_NOT_ALLOWED"));
    }
}
