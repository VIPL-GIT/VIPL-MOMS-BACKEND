package com.tattvamedha.moms.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.ArrayList;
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

/** Phase 11 scenario 8: duplicate and concurrent payment submissions and reversals against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class BillingConcurrencyIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    final UUID PATIENT = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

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
        mvc.perform(post("/api/v1/billing/internal/charges").with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"idempotencyKey":"%s","patientId":"%s","patientName":"Ravi Teja","patientUhid":"UHID-2026-000123",
                                 "sourceService":"test","sourceType":"%s","sourceId":"%s","description":"%s item","chargeCategory":"%s",
                                 "quantity":%s,"unitPrice":%s,"taxPercent":%s,"discountAllowed":true}"""
                                .formatted(key, PATIENT, sourceType, sourceId, category, category, qty, price, tax)))
                .andExpect(status().isOk());
    }

    /** An issued invoice of 500.00 for a fresh patient. */
    String invoice(UUID cashier) throws Exception {
        UUID consult = UUID.randomUUID();
        charge("charge:APPOINTMENT:" + consult, "APPOINTMENT", consult, "CONSULTATION", "1", "500.00", "0");
        var inv = mvc.perform(post("/api/v1/billing/invoices").with(cashier(cashier)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patientId\":\"%s\",\"invoiceType\":\"OPD\"}".formatted(PATIENT)))
                .andExpect(status().isCreated()).andReturn();
        String id = JsonPath.read(inv.getResponse().getContentAsString(), "$.data.invoice.id");
        mvc.perform(post("/api/v1/billing/invoices/" + id + "/issue").with(cashier(cashier))).andExpect(status().isOk());
        return id;
    }

    List<Integer> race(int n, Callable<Integer> call) throws Exception {
        var pool = Executors.newFixedThreadPool(n);
        try {
            List<Callable<Integer>> calls = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                calls.add(call);
            }
            List<Integer> out = new ArrayList<>();
            for (Future<Integer> f : pool.invokeAll(calls)) {
                out.add(f.get());
            }
            return out;
        } finally {
            pool.shutdown();
        }
    }

    @Test
    void doubleSubmittedPaymentIsRecordedOnceAndBothSubmissionsSucceed() throws Exception {
        UUID cashier = UUID.randomUUID();
        String invoiceId = invoice(cashier);
        String key = "pay-" + UUID.randomUUID();
        // The same payment sent twice at the same time (double click, network retry): one payment, both answered OK.
        List<Integer> statuses = race(4, () -> mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashier))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":200,\"paymentMode\":\"CASH\"}")
                        .header("Idempotency-Key", key)).andReturn().getResponse().getStatus());
        assertThat(statuses).allMatch(st -> st == 200 || st == 201); // created, or the original answered for the retry
        assertThat(jdbc.queryForObject("select count(*) from payments where idempotency_key = ?", Integer.class, key)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select paid_amount from invoices where id = ?::uuid", BigDecimal.class, invoiceId))
                .isEqualByComparingTo("200.00");
    }

    @Test
    void twoCashiersCannotOverpayTheSameInvoice() throws Exception {
        UUID cashier = UUID.randomUUID();
        String invoiceId = invoice(cashier);
        // Two different payments of 300 against a 500 balance at the same time: exactly one succeeds.
        List<Integer> statuses = race(2, () -> mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashier))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":300,\"paymentMode\":\"CASH\"}")
                        .header("Idempotency-Key", "pay-" + UUID.randomUUID())).andReturn().getResponse().getStatus());
        assertThat(statuses).containsExactlyInAnyOrder(201, 422);
        assertThat(jdbc.queryForObject("select paid_amount from invoices where id = ?::uuid", BigDecimal.class, invoiceId))
                .isEqualByComparingTo("300.00");
    }

    @Test
    void aPaymentIsReversedOnlyOnceEvenWhenSubmittedTwice() throws Exception {
        UUID cashier = UUID.randomUUID();
        String invoiceId = invoice(cashier);
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashier)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":500,\"paymentMode\":\"CASH\"}").header("Idempotency-Key", "pay-" + UUID.randomUUID()))
                .andExpect(status().isCreated());
        String paymentId = jdbc.queryForObject("select id::text from payments where invoice_id = ?::uuid", String.class, invoiceId);
        List<Integer> statuses = race(3, () -> mvc.perform(post("/api/v1/billing/payments/" + paymentId + "/reverse")
                        .with(cashier(cashier, "billing.payment.reverse")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Card charged twice\"}")).andReturn().getResponse().getStatus());
        assertThat(statuses.stream().filter(s -> s == 200).count()).isEqualTo(1);
        assertThat(statuses).allMatch(s -> s == 200 || s == 409);
        assertThat(jdbc.queryForObject("select paid_amount from invoices where id = ?::uuid", BigDecimal.class, invoiceId))
                .isEqualByComparingTo("0.00");
        assertThat(jdbc.queryForObject("select balance_due from invoices where id = ?::uuid", BigDecimal.class, invoiceId))
                .isEqualByComparingTo("500.00");
        // The ledger has exactly one reversal.
        assertThat(jdbc.queryForObject("select count(*) from ledger_entries where reference_id = ?::uuid and debit > 0", Integer.class, paymentId))
                .isEqualTo(1);
    }

    @Test
    void failedPaymentsReturnErrorsNotSuccess() throws Exception {
        UUID cashier = UUID.randomUUID();
        String invoiceId = invoice(cashier);
        mvc.perform(post("/api/v1/billing/invoices/" + invoiceId + "/payments").with(cashier(cashier)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":-5,\"paymentMode\":\"CASH\"}").header("Idempotency-Key", "pay-" + UUID.randomUUID()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errors[0].field").value("amount"));
        mvc.perform(post("/api/v1/billing/invoices/" + UUID.randomUUID() + "/payments").with(cashier(cashier)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":5,\"paymentMode\":\"CASH\"}").header("Idempotency-Key", "pay-" + UUID.randomUUID()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.success").value(false));
        assertThat(jdbc.queryForObject("select count(*) from payments where invoice_id = ?::uuid", Integer.class, invoiceId)).isZero();
    }
}
