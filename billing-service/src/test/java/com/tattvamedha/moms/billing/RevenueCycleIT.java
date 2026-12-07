package com.tattvamedha.moms.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.billing.room.RoomChargeEngine;
import com.tattvamedha.moms.billing.room.RoomChargeEngine.Occupancy;
import com.tattvamedha.moms.billing.room.RoomChargeEngine.OccupancyInterval;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient;
import com.tattvamedha.moms.common.client.ReferenceDataClient.PriceRef;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Phase 24 revenue cycle against real PostgreSQL: a ten-day inpatient stay with two transfers, OPD billing with a
 * supervised discount, payer split and claim, credit notes, deposits, diagnostics charged on performance, reports and
 * access rules. Admission-service occupancy and catalogue prices are stubbed (other services); the room-charge clock
 * is moved through the stay, real transaction timestamps are left alone.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class RevenueCycleIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.billing.room-charge-cron", () -> "-");
    }

    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID GEN = UUID.randomUUID();
    static final UUID PVT = UUID.randomUUID();
    static final UUID ICU = UUID.randomUUID();
    static final UUID SPECIALIST = UUID.randomUUID();
    static final UUID CBC = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired RoomChargeEngine engine;
    @MockitoBean InternalServiceClient client;
    @MockitoBean ReferenceDataClient references;
    @MockitoBean PatientSelfAccess selfAccess;
    @MockitoBean com.tattvamedha.moms.common.files.FileReferenceClient files;

    final AtomicReference<Occupancy> occupancy = new AtomicReference<>();

    static Instant at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 11, day, hour, minute).atZone(IST).toInstant();
    }

    @BeforeEach
    void stubs() {
        when(client.getOptional(eq("admission-service"), startsWith("/api/v1/admissions/internal/occupancy/"), any(), any(),
                any(ParameterizedTypeReference.class))).thenAnswer(i -> Optional.ofNullable(occupancy.get()).map(ApiResponse::ok));
        when(client.getOptional(eq("hospital-service"), anyString(), any(), any(), any(ParameterizedTypeReference.class)))
                .thenReturn(Optional.of(Map.of("hospitalName", "Synthetic Test Hospital", "city", "Hyderabad", "state", "Telangana")));
        price(GEN, "BED-GEN", "General ward bed", "BED_CHARGE", "1000.00", "0");
        price(PVT, "BED-PVT", "Private room", "BED_CHARGE", "6000.00", "0");
        price(ICU, "BED-ICU", "ICU bed", "BED_CHARGE", "8000.00", "0");
        price(SPECIALIST, "IPD-SPC", "Inpatient specialist visit", "CONSULTATION", "800.00", "0");
        price(CBC, "LAB-CBC", "Complete blood count", "LAB_TEST", "350.00", "0");
    }

    @AfterEach
    void realTime() {
        engine.useClock(Clock.systemUTC());
    }

    void price(UUID id, String code, String name, String type, String amount, String tax) {
        when(references.price(any(), eq(id), any(), any())).thenAnswer(i -> new PriceRef(id, code, name, type, null,
                i.getArgument(2), i.getArgument(3), new BigDecimal(amount), new BigDecimal(tax), "9993", true, "TARIFF"));
    }

    static JwtRequestPostProcessor staff(UUID user, String... perms) {
        String[] base = {"billing.read", "billing.invoice.create", "billing.discount.apply", "billing.payment.collect", "billing.refund.initiate"};
        String[] all = Arrays.copyOf(base, base.length + perms.length);
        System.arraycopy(perms, 0, all, base.length, perms.length);
        return jwt().jwt(j -> j.subject(user.toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("username", "billing-" + user.toString().substring(0, 4)))
                .authorities(Arrays.stream(all).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service")));
    }

    ResultActions internal(String path, String json) throws Exception {
        return mvc.perform(post("/api/v1/billing/internal/" + path).with(service())
                .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    String charge(UUID patient, UUID encounter, UUID admission, String sourceType, UUID sourceId, String category, String qty,
                  String price, String tax, String credits) throws Exception {
        String key = "charge:" + sourceType + ":" + sourceId;
        String body = internal("charges", """
                {"idempotencyKey":"%s","patientId":"%s","patientName":"TEST Revenue Patient","patientUhid":"UHID-TEST-24",
                 "encounterId":%s,"admissionId":%s,"sourceService":"test","sourceType":"%s","sourceId":"%s","description":"%s item",
                 "chargeCategory":"%s","quantity":%s,"unitPrice":%s,"taxPercent":%s,"discountAllowed":true,"creditsIdempotencyKey":%s}"""
                .formatted(key, patient, q(encounter), q(admission), sourceType, sourceId, category, category, qty, price, tax,
                        credits == null ? "null" : "\"" + credits + "\""))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    static String q(UUID id) {
        return id == null ? "null" : "\"" + id + "\"";
    }

    ResultActions as(JwtRequestPostProcessor who, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String json) throws Exception {
        return mvc.perform(req.with(who).contentType(MediaType.APPLICATION_JSON).content(json == null ? "{}" : json));
    }

    String data(ResultActions r, String path) throws Exception {
        Object v = JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
        return String.valueOf(v);
    }

    Occupancy stay(UUID admission, UUID patient, String status, Instant discharged, List<OccupancyInterval> intervals) {
        return new Occupancy(admission, patient, "ADM-TEST", status, at(1, 10, 0), "DISCHARGE_INITIATED".equals(status) ? at(10, 11, 0) : null,
                discharged, intervals);
    }

    static OccupancyInterval bed(UUID service, String ward, String wardType, String tariff, Instant from, Instant to) {
        return new OccupancyInterval(UUID.randomUUID(), UUID.randomUUID(), ward, wardType, tariff, service, "R-" + ward, null, "B1", from, to);
    }

    int roomCharges(UUID admission) {
        return jdbc.queryForObject("SELECT count(*) FROM charges WHERE admission_id = ? AND source_type = 'ROOM_PERIOD' AND status <> 'CANCELLED'",
                Integer.class, admission);
    }

    // ------------------------------------------------------------------ 1. ten-day IPD stay

    @Test
    void tenDayInpatientStayFromAdmissionToSettlement() throws Exception {
        UUID patient = UUID.randomUUID();
        UUID admission = UUID.randomUUID();
        UUID cashier = UUID.randomUUID();
        UUID supervisor = UUID.randomUUID();
        var cashierJwt = staff(cashier, "billing.charge.manual", "billing.settlement.manage");
        var supervisorJwt = staff(supervisor, "billing.discount.approve", "billing.refund.approve", "billing.settlement.manage");

        // Day 1: admission opens the account (idempotent), initial deposit of 10,000 (double submit = one deposit).
        String acc = data(internal("accounts/admissions", """
                {"tenantId":"%s","hospitalId":"%s","admissionId":"%s","patientId":"%s","patientName":"TEST Revenue Patient",
                 "patientUhid":"UHID-TEST-24","admittedAt":"%s"}""".formatted(TENANT, HOSPITAL, admission, patient, at(1, 10, 0))).andExpect(status().isOk()), "$.data");
        String again = data(internal("accounts/admissions", """
                {"admissionId":"%s","patientId":"%s","patientName":"TEST Revenue Patient","admittedAt":"%s"}""".formatted(admission, patient, at(1, 10, 0))), "$.data");
        assertThat(again).isEqualTo(acc);
        String depositJson = """
                {"patientId":"%s","patientName":"TEST Revenue Patient","admissionId":"%s","amount":10000.00,"paymentMode":"CASH"}""".formatted(patient, admission);
        String dep1 = data(mvc.perform(post("/api/v1/billing/deposits").with(cashierJwt).header("Idempotency-Key", "dep-" + admission)
                .contentType(MediaType.APPLICATION_JSON).content(depositJson)).andExpect(status().isCreated()), "$.data.id");
        String dep2 = data(mvc.perform(post("/api/v1/billing/deposits").with(cashierJwt).header("Idempotency-Key", "dep-" + admission)
                .contentType(MediaType.APPLICATION_JSON).content(depositJson)).andExpect(status().isCreated()), "$.data.id");
        assertThat(dep2).isEqualTo(dep1);
        mvc.perform(post("/api/v1/billing/deposits").with(cashierJwt).contentType(MediaType.APPLICATION_JSON).content(depositJson))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REQUIRED"));
        assertThat(jdbc.queryForObject("SELECT account_id FROM deposits WHERE id = ?", UUID.class, UUID.fromString(dep1)).toString()).isEqualTo(acc);

        // Bed stays (admission-service): General from day 1 10:00.
        List<OccupancyInterval> beds = new ArrayList<>(List.of(bed(GEN, "General", "GENERAL", "GENERAL", at(1, 10, 0), null)));
        occupancy.set(stay(admission, patient, "ADMITTED", null, beds));

        // Day 2 08:00: day 1 is posted, day 2 is provisional. Running again (scheduler rerun) posts nothing more.
        engine.useClock(Clock.fixed(at(2, 8, 0), ZoneOffset.UTC));
        as(cashierJwt, get("/api/v1/billing/accounts/" + acc + "/statement"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.room.periods[0].status").value("POSTED"))
                .andExpect(jsonPath("$.data.room.periods[1].status").value("PROVISIONAL"));
        as(cashierJwt, get("/api/v1/billing/accounts/" + acc + "/statement"), null).andExpect(status().isOk());
        assertThat(roomCharges(admission)).isEqualTo(1);

        // Day 2: specialist visit charged by billing staff from the catalogue (price never typed in).
        as(cashierJwt, post("/api/v1/billing/accounts/" + acc + "/charges").header("Idempotency-Key", "spc-" + admission),
                "{\"serviceId\":\"%s\",\"quantity\":1,\"reason\":\"Cardiology review, bedside\"}".formatted(SPECIALIST))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.netAmount").value(800.0));
        as(cashierJwt, post("/api/v1/billing/accounts/" + acc + "/charges").header("Idempotency-Key", "spc-" + admission),
                "{\"serviceId\":\"%s\",\"quantity\":1,\"reason\":\"Cardiology review, bedside\"}".formatted(SPECIALIST)).andExpect(status().isOk());
        as(cashierJwt, post("/api/v1/billing/accounts/" + acc + "/charges").header("Idempotency-Key", "cbc-" + admission),
                "{\"serviceId\":\"%s\",\"quantity\":1,\"reason\":\"try\"}".formatted(CBC))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("SERVICE_NOT_MANUALLY_BILLABLE"));
        as(cashierJwt, post("/api/v1/billing/accounts/" + acc + "/charges").header("Idempotency-Key", "neg-" + admission),
                "{\"serviceId\":\"%s\",\"quantity\":-1,\"reason\":\"negative\"}".formatted(SPECIALIST)).andExpect(status().isBadRequest());

        // Day 3 lab (400), day 4 pharmacy 10 x 22.40 then 2 returned before invoicing, day 5 imaging (1,200).
        charge(patient, null, admission, "CLINICAL_ORDER", UUID.randomUUID(), "LAB", "1", "400.00", "0", null);
        UUID line = UUID.randomUUID();
        charge(patient, null, admission, "DISPENSE_LINE", line, "PHARMACY", "10", "22.40", "12", null);
        charge(patient, null, admission, "DISPENSE_RETURN", UUID.randomUUID(), "PHARMACY", "-2", "22.40", "12", "charge:DISPENSE_LINE:" + line);
        charge(patient, null, admission, "CLINICAL_ORDER", UUID.randomUUID(), "RADIOLOGY", "1", "1200.00", "0", null);

        // Day 4 14:00 transfer to a private room (6,000/day: GST 5% by the platform rule), day 7 09:00 to ICU (exempt).
        beds.set(0, bed(GEN, "General", "GENERAL", "GENERAL", at(1, 10, 0), at(4, 14, 0)));
        beds.add(bed(PVT, "Private", "PRIVATE_ROOM", "PRIVATE", at(4, 14, 0), at(7, 9, 0)));
        beds.add(bed(ICU, "ICU", "ICU", "ICU", at(7, 9, 0), null));
        engine.useClock(Clock.fixed(at(9, 20, 0), ZoneOffset.UTC));
        String interim = mvc.perform(get("/api/v1/billing/accounts/" + acc + "/statement").with(cashierJwt)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(roomCharges(admission)).isEqualTo(8); // days 1-8 closed; day 9 still running
        assertThat((Boolean) JsonPath.read(interim, "$.data.readyToSettle")).isFalse();
        // Local QA 5 Dec 2026: before invoicing, the checklist must not say the patient's share is fully paid.
        assertThat(JsonPath.<List<String>>read(interim, "$.data.settlementChecks[?(@.code == 'PATIENT_BALANCE')].message"))
                .containsExactly("Nothing owed on issued invoices yet (charges still to be invoiced)");
        mvc.perform(get("/api/v1/billing/accounts/" + acc + "/statement.pdf").with(cashierJwt)).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"));
        assertThat(jdbc.queryForObject("SELECT net_amount FROM charges WHERE admission_id = ? AND source_type = 'ROOM_PERIOD' AND description LIKE '%2026-11-04'",
                BigDecimal.class, admission)).isEqualByComparingTo("6300.00");
        assertThat(jdbc.queryForObject("SELECT tax_basis FROM charges WHERE admission_id = ? AND source_type = 'ROOM_PERIOD' AND description LIKE '%2026-11-07'",
                String.class, admission)).startsWith("RULE_EXEMPT");

        // Finalising room charges needs the doctor's discharge authorisation first.
        engine.useClock(Clock.fixed(at(10, 11, 30), ZoneOffset.UTC));
        as(cashierJwt, post("/api/v1/billing/accounts/" + acc + "/finalize-room-charges"), null)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("DISCHARGE_NOT_AUTHORISED"));
        occupancy.set(stay(admission, patient, "DISCHARGE_INITIATED", null, beds));
        as(cashierJwt, post("/api/v1/billing/accounts/" + acc + "/finalize-room-charges"), null).andExpect(status().isOk());
        // Day 10 left at 11:30, before the 12:00 checkout: 9 room days. 3 x 1,000 + 3 x 6,300 + 3 x 8,000 = 45,900.
        assertThat(roomCharges(admission)).isEqualTo(9);
        assertThat(jdbc.queryForObject("SELECT sum(net_amount) FROM charges WHERE admission_id = ? AND source_type = 'ROOM_PERIOD' AND status <> 'CANCELLED'",
                BigDecimal.class, admission)).isEqualByComparingTo("45900.00");

        // Discharge is not cleared before settlement.
        mvc.perform(get("/api/v1/billing/internal/admissions/" + admission + "/balance").with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(jsonPath("$.data.cleared").value(false));

        // Final bill: 45,900 room + 800 specialist + 400 lab + 224.00 - 44.80 pharmacy + 1,200 imaging = 48,479.20.
        String inv = data(as(cashierJwt, post("/api/v1/billing/invoices"),
                "{\"patientId\":\"%s\",\"accountId\":\"%s\",\"invoiceType\":\"IPD\",\"finalBill\":true}".formatted(patient, acc))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.invoice.totalAmount").value(48479.20)), "$.data.invoice.id");
        as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/issue"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.invoice.taxAmount").value(919.20)) // room 3 x 300 + pharmacy 24.00 - 4.80 returned (inclusive)
                .andReturn();
        assertThat(jdbc.queryForObject("SELECT cgst_amount + sgst_amount = tax_amount FROM invoices WHERE id = ?", Boolean.class, UUID.fromString(inv))).isTrue();

        // Deposit applied (twice-clicked: applied once), then two payments: 20,000 cash and the rest by UPI.
        as(cashierJwt, post("/api/v1/billing/accounts/" + acc + "/apply-deposits").header("Idempotency-Key", "apply-" + acc), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totals.depositBalance").value(0));
        as(cashierJwt, post("/api/v1/billing/accounts/" + acc + "/apply-deposits").header("Idempotency-Key", "apply-" + acc), null)
                .andExpect(status().isUnprocessableEntity());
        as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/payments").header("Idempotency-Key", "pay1-" + inv),
                "{\"amount\":20000.00,\"paymentMode\":\"CASH\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.invoice.balanceDue").value(18479.20));
        as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/payments").header("Idempotency-Key", "pay2-" + inv),
                "{\"amount\":18479.21,\"paymentMode\":\"UPI\",\"transactionReference\":\"UPI-TEST-1\"}").andExpect(status().isUnprocessableEntity());
        String upi = data(as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/payments").header("Idempotency-Key", "pay2-" + inv),
                "{\"amount\":18479.20,\"paymentMode\":\"UPI\",\"transactionReference\":\"UPI-TEST-1\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.invoice.status").value("PAID")), "$.data.payments[2].id");
        assertThat(jdbc.queryForObject("SELECT reconciliation_status FROM payments WHERE id = ?", String.class, UUID.fromString(upi))).isEqualTo("PENDING");

        // Settlement passes every check; the discharge is now cleared.
        as(cashierJwt, post("/api/v1/billing/accounts/" + acc + "/settle"), "{\"note\":\"Final bill paid\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.account.status").value("SETTLED"))
                .andExpect(jsonPath("$.data.totals.patientDue").value(0))
                .andExpect(jsonPath("$.data.totals.depositsApplied").value(10000.0));
        mvc.perform(get("/api/v1/billing/internal/admissions/" + admission + "/balance").with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(jsonPath("$.data.cleared").value(true));

        // Bed released at 12:30 (after the cutoff) and the clock moves on: no room day after the finalised time.
        beds.set(2, bed(ICU, "ICU", "ICU", "ICU", at(7, 9, 0), at(10, 12, 30)));
        occupancy.set(stay(admission, patient, "DISCHARGED", at(10, 12, 30), beds));
        engine.useClock(Clock.fixed(at(12, 9, 0), ZoneOffset.UTC));
        engine.closeEndedPeriods();
        assertThat(roomCharges(admission)).isEqualTo(9);

        // Final bill PDF is stored once and served byte-for-byte.
        String sha1 = mvc.perform(get("/api/v1/billing/accounts/" + acc + "/final-bill.pdf").with(cashierJwt)).andExpect(status().isOk())
                .andReturn().getResponse().getHeader("X-Document-SHA256");
        String sha2 = mvc.perform(get("/api/v1/billing/accounts/" + acc + "/final-bill.pdf").with(cashierJwt)).andExpect(status().isOk())
                .andReturn().getResponse().getHeader("X-Document-SHA256");
        assertThat(sha2).isEqualTo(sha1);
        String invSha = mvc.perform(get("/api/v1/billing/invoices/" + inv + "/pdf").with(cashierJwt)).andExpect(status().isOk())
                .andReturn().getResponse().getHeader("X-Document-SHA256");
        assertThat(invSha).hasSize(64);
        writeSample("SAMPLE_IPD_Final_Bill_synthetic.pdf", "/api/v1/billing/accounts/" + acc + "/final-bill.pdf", cashierJwt);
        writeSample("SAMPLE_IPD_Tax_Invoice_synthetic.pdf", "/api/v1/billing/invoices/" + inv + "/pdf", cashierJwt);

        // A lab charge arriving after settlement reopens the account and is flagged, never lost.
        charge(patient, null, admission, "CLINICAL_ORDER", UUID.randomUUID(), "LAB", "1", "250.00", "0", null);
        assertThat(jdbc.queryForObject("SELECT status || ':' || late_charge_pending FROM billing_accounts WHERE id = ?", String.class,
                UUID.fromString(acc))).isEqualTo("OPEN:true");
        mvc.perform(get("/api/v1/billing/accounts/" + acc + "/final-bill.pdf").with(cashierJwt)).andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/billing/internal/admissions/" + admission + "/balance").with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(jsonPath("$.data.cleared").value(false));
        // History is complete.
        assertThat(jdbc.queryForList("SELECT DISTINCT event_type FROM billing_account_events WHERE account_id = ?", String.class, UUID.fromString(acc)))
                .contains("ACCOUNT_OPENED", "DEPOSIT_RECEIVED", "CHARGE_POSTED", "CREDIT_POSTED", "ROOM_CHARGES_FINALISED",
                        "INVOICE_ISSUED", "DEPOSIT_APPLIED", "PAYMENT_RECEIVED", "ACCOUNT_SETTLED", "LATE_CHARGE_AFTER_SETTLEMENT");
        assertThat(supervisorJwt).isNotNull();
    }

    void writeSample(String name, String path, JwtRequestPostProcessor who) throws Exception {
        String dir = System.getenv("MOMS_IT_SAMPLE_DIR");
        if (dir == null) {
            return;
        }
        byte[] pdf = mvc.perform(get(path).with(who)).andReturn().getResponse().getContentAsByteArray();
        java.nio.file.Files.write(java.nio.file.Path.of(dir, name), pdf);
    }

    // ------------------------------------------------------------------ 2. OPD: discount approval, payer, credit note, refund

    @Test
    void opdDiscountApprovalPayerSplitCreditNoteAndRefund() throws Exception {
        UUID patient = UUID.randomUUID();
        UUID encounter = UUID.randomUUID();
        UUID appointment = UUID.randomUUID();
        UUID cashier = UUID.randomUUID();
        UUID supervisor = UUID.randomUUID();
        var cashierJwt = staff(cashier, "billing.payer.manage", "billing.claim.manage");
        var supervisorJwt = staff(supervisor, "billing.discount.approve", "billing.refund.approve", "billing.creditnote.issue", "billing.payer.manage");

        // Consultation at check-in, encounter opens, lab and pharmacy on the encounter: one OPD account.
        charge(patient, null, null, "APPOINTMENT", appointment, "CONSULTATION", "1", "1000.00", "0", null);
        internal("charges/encounter-links", "{\"sourceType\":\"APPOINTMENT\",\"sourceId\":\"%s\",\"encounterId\":\"%s\"}".formatted(appointment, encounter))
                .andExpect(status().isOk());
        charge(patient, encounter, null, "CLINICAL_ORDER", UUID.randomUUID(), "LAB", "1", "800.00", "0", null);
        UUID line = UUID.randomUUID();
        charge(patient, encounter, null, "DISPENSE_LINE", line, "PHARMACY", "5", "44.80", "12", null); // 224.00 incl. 24.00 GST
        String acc = data(mvc.perform(get("/api/v1/billing/accounts/for-visit").param("encounterId", encounter.toString()).with(cashierJwt))
                .andExpect(status().isOk()), "$.data.id");
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT account_id) FROM charges WHERE patient_id = ?", Integer.class, patient)).isEqualTo(1);

        // Corporate payer: 80% after co-pay, capped at 1,500.
        as(cashierJwt, put("/api/v1/billing/accounts/" + acc + "/payer"), """
                {"payerType":"CORPORATE","payerName":"TEST Corporate Ltd","policyNumber":"EMP-001","coverageLimit":1500.00,
                 "copayPercent":20,"reason":"Employee health scheme letter"}""").andExpect(status().isOk());

        String inv = data(as(cashierJwt, post("/api/v1/billing/invoices"), "{\"patientId\":\"%s\",\"accountId\":\"%s\",\"invoiceType\":\"OPD\"}"
                .formatted(patient, acc)).andExpect(status().isCreated()).andExpect(jsonPath("$.data.invoice.totalAmount").value(2024.00)), "$.data.invoice.id");

        // 15% discount: above the cashier's 10% -> request; the requester cannot approve; a supervisor can.
        as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/discount"), "{\"amount\":303.60,\"reason\":\"Staff family\"}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("DISCOUNT_APPROVAL_REQUIRED"));
        as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/discount"), "{\"amount\":303.60,\"reason\":\"Staff family\",\"requestApproval\":true}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.invoice.discountStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.invoice.totalAmount").value(2024.00));
        as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/issue"), null)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("DISCOUNT_APPROVAL_PENDING"));
        as(staff(cashier, "billing.discount.approve"), post("/api/v1/billing/invoices/" + inv + "/discount/approve"), null)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL_NOT_ALLOWED"));
        // A hospital that allows one-person discount approval: the same cashier (with approval rights, within their
        // limit) may now approve their own request. The setting is switched back afterwards.
        as(staff(UUID.randomUUID(), "hospital.report-verification.manage"), put("/api/v1/billing/settings/second-person/discount"),
                "{\"secondPersonRequired\":false,\"reason\":\"One billing supervisor per shift\"}").andExpect(status().isOk());
        // Discount goes to the exempt consultation and lab first: no GST change. Total 2,024.00 - 303.60 = 1,720.40.
        as(staff(cashier, "billing.discount.approve"), post("/api/v1/billing/invoices/" + inv + "/discount/approve"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.invoice.discountStatus").value("APPROVED"))
                .andExpect(jsonPath("$.data.invoice.totalAmount").value(1720.40))
                .andExpect(jsonPath("$.data.invoice.taxAmount").value(24.00))
                .andExpect(jsonPath("$.data.invoice.discountApprovalPermission").value("billing.discount.approve"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE payload::text LIKE '%INVOICE_DISCOUNT_SELF_APPROVED%'", Integer.class)).isEqualTo(1);
        as(staff(UUID.randomUUID(), "hospital.report-verification.manage"), put("/api/v1/billing/settings/second-person/discount"),
                "{\"secondPersonRequired\":true,\"reason\":\"Back to two people\"}").andExpect(status().isOk());

        // Issue: payer 80% of 1,720.40 = 1,376.32 (below the 1,500 cap); patient 344.08.
        as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/issue"), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.invoice.payerAmount").value(1376.32))
                .andExpect(jsonPath("$.data.invoice.patientAmount").value(344.08))
                .andExpect(jsonPath("$.data.invoice.balanceDue").value(344.08));
        as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/payments").header("Idempotency-Key", "opd-pay-" + inv),
                "{\"amount\":344.08,\"paymentMode\":\"CASH\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.invoice.status").value("PAID"));
        String payment = JsonPath.read(mvc.perform(get("/api/v1/billing/invoices/" + inv).with(cashierJwt)).andReturn().getResponse()
                .getContentAsString(), "$.data.payments[0].id");

        // Claim limited to the payer's share; settled short; the shortfall moves to the patient with a reason.
        String claim = data(as(cashierJwt, post("/api/v1/billing/claims"), """
                {"invoiceId":"%s","insurerName":"TEST Corporate Ltd","policyNumber":"EMP-001","claimedAmount":1400.00}""".formatted(inv))
                .andExpect(status().isUnprocessableEntity()), "$.code");
        assertThat(claim).isEqualTo("CLAIM_EXCEEDS_INVOICE");
        String claimId = data(as(cashierJwt, post("/api/v1/billing/claims"), """
                {"invoiceId":"%s","insurerName":"TEST Corporate Ltd","policyNumber":"EMP-001","claimedAmount":1376.32}""".formatted(inv))
                .andExpect(status().isCreated()), "$.data.id");
        for (String step : List.of("{\"status\":\"SUBMITTED\"}", "{\"status\":\"PARTIALLY_APPROVED\",\"approvedAmount\":1300.00}",
                "{\"status\":\"SETTLED\",\"settledAmount\":1300.00}")) {
            as(cashierJwt, post("/api/v1/billing/claims/" + claimId + "/transition"), step).andExpect(status().isOk());
        }
        assertThat(jdbc.queryForObject("SELECT payer_settled_amount FROM invoices WHERE id = ?", BigDecimal.class, UUID.fromString(inv)))
                .isEqualByComparingTo("1300.00");
        as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/payer-shortfall"), "{\"amount\":76.32,\"reason\":\"Claim settled short (non-payable items)\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.invoice.balanceDue").value(76.32))
                .andExpect(jsonPath("$.data.invoice.status").value("PARTIALLY_PAID"));

        // Medicine returned after invoicing: the credit waits for a credit note and is never put on a new invoice.
        charge(patient, encounter, null, "DISPENSE_RETURN", UUID.randomUUID(), "PHARMACY", "-5", "44.80", "12", "charge:DISPENSE_LINE:" + line);
        as(cashierJwt, post("/api/v1/billing/invoices"), "{\"patientId\":\"%s\",\"accountId\":\"%s\",\"invoiceType\":\"OPD\"}".formatted(patient, acc))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("NOTHING_TO_BILL"));
        as(cashierJwt, post("/api/v1/billing/accounts/" + acc + "/credit-notes"), "{\"reason\":\"Medicine returned unused\"}").andExpect(status().isForbidden());
        String cn = data(as(supervisorJwt, post("/api/v1/billing/accounts/" + acc + "/credit-notes"), "{\"reason\":\"Medicine returned unused\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].amount").value(224.00)), "$.data[0].id");
        // Patient share 420.40 - credit 224.00 = 196.40; paid 344.08 -> overpaid 147.68, refundable.
        as(cashierJwt, get("/api/v1/billing/invoices/" + inv), null).andExpect(jsonPath("$.data.invoice.balanceDue").value(0))
                .andExpect(jsonPath("$.data.refundableAmount").value(147.68))
                .andExpect(jsonPath("$.data.invoice.totalAmount").value(1720.40)); // the invoice itself never changes
        mvc.perform(get("/api/v1/billing/credit-notes/" + cn + "/pdf").with(cashierJwt)).andExpect(status().isOk());

        // Refund: maker-checker, double refund refused.
        String refund = data(as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/refunds").header("Idempotency-Key", "rf-" + inv), """
                {"paymentId":"%s","amount":147.68,"refundMode":"CASH","reason":"Returned medicine"}""".formatted(payment)).andExpect(status().isCreated()), "$.data.id");
        String replay = data(as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/refunds").header("Idempotency-Key", "rf-" + inv), """
                {"paymentId":"%s","amount":147.68,"refundMode":"CASH","reason":"Returned medicine"}""".formatted(payment)).andExpect(status().isCreated()), "$.data.id");
        assertThat(replay).isEqualTo(refund);
        as(cashierJwt, post("/api/v1/billing/invoices/" + inv + "/refunds"), """
                {"paymentId":"%s","amount":200.00,"refundMode":"CASH","reason":"again"}""".formatted(payment)).andExpect(status().isUnprocessableEntity());
        as(supervisorJwt, post("/api/v1/billing/refunds/" + refund + "/approve"), null).andExpect(status().isOk());
        as(supervisorJwt, post("/api/v1/billing/refunds/" + refund + "/paid"), "{\"transactionReference\":\"CASH-DESK\"}").andExpect(status().isOk());
        writeSample("SAMPLE_OPD_Invoice_synthetic.pdf", "/api/v1/billing/invoices/" + inv + "/pdf", cashierJwt);
        writeSample("SAMPLE_Credit_Note_synthetic.pdf", "/api/v1/billing/credit-notes/" + cn + "/pdf", cashierJwt);

        // An encounter and another visit can never be invoiced together.
        UUID other = UUID.randomUUID();
        String a = charge(patient, other, null, "CLINICAL_ORDER", UUID.randomUUID(), "LAB", "1", "100.00", "0", null);
        String b = charge(patient, null, null, "DISPENSE_LINE", UUID.randomUUID(), "PHARMACY", "1", "10.00", "0", null);
        as(cashierJwt, post("/api/v1/billing/invoices"), "{\"patientId\":\"%s\",\"invoiceType\":\"OPD\",\"chargeIds\":[\"%s\",\"%s\"]}".formatted(patient, a, b))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("CHARGES_FROM_SEVERAL_VISITS"));
    }

    // ------------------------------------------------------------------ 3. diagnostics charged on performance

    @Test
    void diagnosticsHeldUntilPerformedWhenHospitalPolicySaysSo() throws Exception {
        UUID admin = UUID.randomUUID();
        var cashierJwt = staff(UUID.randomUUID());
        String policy = """
                {"roomBillingMode":"CALENDAR_DAY","checkoutCutoff":"12:00","graceMinutes":60,"partialPeriodRule":"FULL","halfDayHours":6,
                 "sameDayTransferRule":"HIGHER_TARIFF","labChargePoint":"PERFORMED","radiologyChargePoint":"ORDER",
                 "cashierDiscountLimitPercent":10,"supervisorDiscountLimitPercent":50,"gstin":"36AABCT1234A1Z5","reason":"Bill tests on collection"}""";
        as(cashierJwt, put("/api/v1/billing/policy"), policy).andExpect(status().isForbidden());
        as(staff(admin, "billing.policy.manage"), put("/api/v1/billing/policy"), policy.replace("36AABCT1234A1Z5", "BAD"))
                .andExpect(status().isBadRequest());
        as(staff(admin, "billing.policy.manage"), put("/api/v1/billing/policy"), policy).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.labChargePoint").value("PERFORMED"));
        try {
            UUID patient = UUID.randomUUID();
            UUID encounter = UUID.randomUUID();
            UUID order = UUID.randomUUID();
            charge(patient, encounter, null, "CLINICAL_ORDER", order, "LAB", "1", "300.00", "0", null);
            assertThat(jdbc.queryForObject("SELECT status FROM charges WHERE source_id = ?", String.class, order)).isEqualTo("PENDING");
            as(cashierJwt, post("/api/v1/billing/invoices"), "{\"patientId\":\"%s\",\"invoiceType\":\"OPD\"}".formatted(patient))
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("NOTHING_TO_BILL"));
            String confirm = "{\"sourceType\":\"CLINICAL_ORDER\",\"sourceId\":\"%s\",\"performedAt\":\"%s\"}".formatted(order, Instant.now());
            internal("charges/confirmations", confirm).andExpect(jsonPath("$.data").value(1));
            internal("charges/confirmations", confirm).andExpect(jsonPath("$.data").value(0)); // redelivered: nothing more
            assertThat(jdbc.queryForObject("SELECT status FROM charges WHERE source_id = ?", String.class, order)).isEqualTo("UNBILLED");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entries WHERE reference_id = (SELECT id FROM charges WHERE source_id = ?)",
                    Integer.class, order)).isEqualTo(1);

            // The lab confirmed collection before the charge arrived (separate outbox relays): billable at once.
            UUID early = UUID.randomUUID();
            internal("charges/confirmations", "{\"sourceType\":\"CLINICAL_ORDER\",\"sourceId\":\"%s\"}".formatted(early)).andExpect(status().isOk());
            charge(patient, encounter, null, "CLINICAL_ORDER", early, "LAB", "1", "300.00", "0", null);
            assertThat(jdbc.queryForObject("SELECT status FROM charges WHERE source_id = ?", String.class, early)).isEqualTo("UNBILLED");

            // Cancelled before collection: a pending charge is voided without touching the ledger.
            UUID cancelled = UUID.randomUUID();
            charge(patient, encounter, null, "CLINICAL_ORDER", cancelled, "LAB", "1", "300.00", "0", null);
            internal("charges/cancellations", "{\"sourceType\":\"CLINICAL_ORDER\",\"sourceId\":\"%s\",\"reason\":\"Order cancelled\"}".formatted(cancelled))
                    .andExpect(status().isOk());
            assertThat(jdbc.queryForObject("SELECT status FROM charges WHERE source_id = ?", String.class, cancelled)).isEqualTo("CANCELLED");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entries WHERE reference_id = (SELECT id FROM charges WHERE source_id = ?)",
                    Integer.class, cancelled)).isZero();
            // Imaging stays billed at order (separate setting).
            UUID scan = UUID.randomUUID();
            charge(patient, encounter, null, "CLINICAL_ORDER", scan, "RADIOLOGY", "1", "900.00", "0", null);
            assertThat(jdbc.queryForObject("SELECT status FROM charges WHERE source_id = ?", String.class, scan)).isEqualTo("UNBILLED");
            as(staff(admin, "billing.report.read"), get("/api/v1/billing/policy/history"), null).andExpect(jsonPath("$.data[0].reason").value("Bill tests on collection"));
        } finally {
            as(staff(admin, "billing.policy.manage"), put("/api/v1/billing/policy"), policy.replace("\"PERFORMED\"", "\"ORDER\"").replace("Bill tests on collection", "Back to order"))
                    .andExpect(status().isOk());
        }
    }

    // ------------------------------------------------------------------ 4. deposits refund, reconciliation, reports, access

    @Test
    void depositRefundReconciliationReportsAndAccess() throws Exception {
        UUID patient = UUID.randomUUID();
        UUID cashier = UUID.randomUUID();
        var cashierJwt = staff(cashier);
        var supervisorJwt = staff(UUID.randomUUID(), "billing.refund.approve", "billing.payment.reconcile", "billing.report.read");
        String dep = data(mvc.perform(post("/api/v1/billing/deposits").with(cashierJwt).header("Idempotency-Key", "d-" + patient)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"patientId":"%s","patientName":"TEST Advance Patient","amount":5000.00,"paymentMode":"UPI","transactionReference":"UPI-777"}""".formatted(patient)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.reconciliationStatus").value("PENDING")), "$.data.id");
        mvc.perform(post("/api/v1/billing/deposits").with(cashierJwt).header("Idempotency-Key", "d2-" + patient).contentType(MediaType.APPLICATION_JSON)
                .content("{\"patientId\":\"%s\",\"patientName\":\"x\",\"amount\":10.00,\"paymentMode\":\"UPI\"}".formatted(patient)))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("TRANSACTION_REFERENCE_REQUIRED"));

        // Refund 3,000 of the 5,000 deposit; a second request for 2,500 exceeds what is not yet reserved.
        String r1 = data(as(cashierJwt, post("/api/v1/billing/deposits/" + dep + "/refunds"),
                "{\"amount\":3000.00,\"refundMode\":\"UPI\",\"reason\":\"Treatment deferred\"}").andExpect(status().isOk()), "$.data.id");
        as(cashierJwt, post("/api/v1/billing/deposits/" + dep + "/refunds"), "{\"amount\":2500.00,\"refundMode\":\"UPI\",\"reason\":\"again\"}")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("REFUND_EXCEEDS_DEPOSIT"));
        as(staff(cashier, "billing.refund.approve"), post("/api/v1/billing/refunds/" + r1 + "/approve"), null).andExpect(status().isForbidden());
        as(supervisorJwt, post("/api/v1/billing/refunds/" + r1 + "/approve"), null).andExpect(status().isOk());
        as(supervisorJwt, post("/api/v1/billing/refunds/" + r1 + "/paid"), "{\"transactionReference\":\"NEFT-1\"}").andExpect(status().isOk());
        as(supervisorJwt, post("/api/v1/billing/refunds/" + r1 + "/paid"), "{\"transactionReference\":\"NEFT-1\"}").andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT balance || '/' || refunded_amount FROM deposits WHERE id = ?", String.class, UUID.fromString(dep)))
                .isEqualTo("2000.00/3000.00");
        as(cashierJwt, post("/api/v1/billing/deposits/" + dep + "/reconcile"), "{\"status\":\"RECONCILED\",\"note\":\"x\"}").andExpect(status().isForbidden());
        as(supervisorJwt, post("/api/v1/billing/deposits/" + dep + "/reconcile"), "{\"status\":\"RECONCILED\",\"note\":\"Bank statement 30 Nov\"}")
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/billing/deposits/" + dep + "/receipt.pdf").with(cashierJwt)).andExpect(status().isOk());

        // Reports keep cash, deposits held and billed revenue apart; cashiers cannot read them.
        as(cashierJwt, get("/api/v1/billing/reports/summary"), null).andExpect(status().isForbidden());
        String summary = mvc.perform(get("/api/v1/billing/reports/summary").with(supervisorJwt)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(new BigDecimal(String.valueOf((Object) JsonPath.read(summary, "$.data.cash.deposits")))).isGreaterThanOrEqualTo(new BigDecimal("5000"));
        assertThat(new BigDecimal(String.valueOf((Object) JsonPath.read(summary, "$.data.position.deposits_held")))).isGreaterThanOrEqualTo(new BigDecimal("2000"));
        mvc.perform(get("/api/v1/billing/reports/collections").param("format", "csv").with(supervisorJwt)).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("text/csv")));

        // Another hospital's staff cannot see this account; the patient app sees only its own records.
        UUID accountOfOther = UUID.randomUUID();
        charge(patient, UUID.randomUUID(), null, "CLINICAL_ORDER", accountOfOther, "LAB", "1", "100.00", "0", null);
        String acc = jdbc.queryForObject("SELECT account_id FROM charges WHERE source_id = ?", UUID.class, accountOfOther).toString();
        var otherHospital = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                .claim("hospitalId", UUID.randomUUID().toString())).authorities(new SimpleGrantedAuthority("billing.read"));
        mvc.perform(get("/api/v1/billing/accounts/" + acc + "/statement").with(otherHospital)).andExpect(status().isNotFound());
        var app = jwt().jwt(j -> j.subject(UUID.randomUUID().toString())).authorities(new SimpleGrantedAuthority("patient.self.read"));
        when(selfAccess.links()).thenReturn(List.of(new PatientSelfAccess.Link(UUID.randomUUID(), TENANT)));
        mvc.perform(get("/api/v1/billing/me/deposits/" + dep + "/receipt.pdf").with(app)).andExpect(status().isNotFound());
        when(selfAccess.links()).thenReturn(List.of(new PatientSelfAccess.Link(patient, TENANT)));
        mvc.perform(get("/api/v1/billing/me/deposits/" + dep + "/receipt.pdf").with(app)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/billing/me/accounts/" + acc).with(app)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notYetInvoiced").value(100.0));
    }

    // ------------------------------------------------------------------ 5. bed-days posted before Phase 24

    @Test
    void bedDaysPostedByTheOldJobAreNotChargedAgain() throws Exception {
        UUID patient = UUID.randomUUID();
        UUID admission = UUID.randomUUID();
        // The old admission-service job posted day 1 and day 2.
        for (String day : List.of("2026-11-01", "2026-11-02")) {
            UUID src = UUID.nameUUIDFromBytes((admission + ":" + day).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            internal("charges", """
                    {"idempotencyKey":"charge:BED_DAY:%s:%s","patientId":"%s","patientName":"TEST Legacy","admissionId":"%s","sourceService":"admission-service",
                     "sourceType":"BED_DAY","sourceId":"%s","description":"Bed charges - General (%s)","chargeCategory":"BED_CHARGE","quantity":1,
                     "unitPrice":1000.00,"taxPercent":0,"discountAllowed":false}""".formatted(admission, day, patient, admission, src, day))
                    .andExpect(status().isOk());
        }
        occupancy.set(stay(admission, patient, "ADMITTED", null, List.of(bed(GEN, "General", "GENERAL", "GENERAL", at(1, 10, 0), null))));
        engine.useClock(Clock.fixed(at(4, 6, 0), ZoneOffset.UTC));
        String acc = jdbc.queryForObject("SELECT id FROM billing_accounts WHERE admission_id = ?", UUID.class, admission).toString();
        mvc.perform(get("/api/v1/billing/accounts/" + acc + "/statement").with(staff(UUID.randomUUID()))).andExpect(status().isOk());
        // Days 1 and 2 stay as posted; only day 3 is new.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM charges WHERE admission_id = ? AND status <> 'CANCELLED'", Integer.class, admission)).isEqualTo(3);
        assertThat(roomCharges(admission)).isEqualTo(1);
    }
}
