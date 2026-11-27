package com.tattvamedha.moms.pharmacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.pharmacy.service.impl.StockServiceImpl.MedicineRef;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Flow G against real PostgreSQL: FEFO, partial dispensing, over-dispense protection, returns, ledger. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class DispensingIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID PARACETAMOL = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean InternalServiceClient client;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void stubs() {
        when(client.getOptional(eq("medicine-service"), anyString(), any(), any(), any()))
                .thenReturn(Optional.of(ApiResponse.ok(new MedicineRef(PARACETAMOL, "Paracetamol 500", "Paracetamol", "ACTIVE", new BigDecimal("12.00")))));
    }

    static JwtRequestPostProcessor pharmacist() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("staffId", UUID.randomUUID().toString()).claim("username", "pharmacist"))
                .authorities(Arrays.stream(new String[]{"pharmacy.read", "pharmacy.store.manage", "pharmacy.stock.manage",
                        "pharmacy.stock.adjust", "pharmacy.dispense", "pharmacy.return.process"}).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service")));
    }

    private String receive(String store, String batch, LocalDate expiry, int qty) throws Exception {
        var r = mvc.perform(post("/api/v1/pharmacy/stock/receipts").with(pharmacist()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"storeId":"%s","medicineId":"%s","batchNumber":"%s","expiryDate":"%s","quantity":%d,
                                 "unitCost":1.20,"mrp":2.50,"sellingPrice":2.00,"supplierName":"MedSupply"}""".formatted(store, PARACETAMOL, batch, expiry, qty)))
                .andExpect(status().isCreated()).andReturn();
        return JsonPath.read(r.getResponse().getContentAsString(), "$.data.id");
    }

    @Test
    void fefoPartialDispenseReturnAndLedger() throws Exception {
        var s = mvc.perform(post("/api/v1/pharmacy/stores").with(pharmacist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"OPD-" + System.nanoTime() % 10000 + "\",\"name\":\"OPD Pharmacy\",\"storeType\":\"OPD\"}"))
                .andExpect(status().isCreated()).andReturn();
        String store = JsonPath.read(s.getResponse().getContentAsString(), "$.data.id");
        String late = receive(store, "B-LATE", LocalDate.now().plusMonths(18), 20);
        String early = receive(store, "B-EARLY", LocalDate.now().plusMonths(3), 6);

        UUID rxId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        mvc.perform(post("/api/v1/pharmacy/internal/prescriptions").with(service()).header("Idempotency-Key", "prescription:" + rxId)
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"prescriptionId":"%s","prescriptionNumber":"RX-2026-000001","encounterId":"%s","patientId":"%s",
                                 "patientName":"Sita Devi","prescriberId":"%s","prescriberName":"Dr. Meera","issuedAt":"2026-11-06T05:00:00Z",
                                 "items":[{"prescriptionItemId":"%s","medicineId":"%s","medicineName":"Paracetamol 500","dose":"500 mg",
                                 "frequency":"1-1-1","quantity":15}]}""".formatted(rxId, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), itemId, PARACETAMOL)))
                .andExpect(status().isOk());
        String pharmacyRx = jdbc.queryForObject("select id::text from pharmacy_prescriptions where prescription_id = ?", String.class, rxId);
        // Pharmacists of this hospital see a new item in their worklist.
        assertThat(jdbc.queryForObject("""
                select count(*) from outbox_events where event_type = 'NOTIFICATION_STAFF_WORKLIST_ITEM'
                  and payload->'metadata'->>'audienceAuthority' = 'pharmacy.dispense' and payload->>'idempotencyKey' = ?""",
                Integer.class, "pharmacy-prescription:" + pharmacyRx)).isEqualTo(1);
        String line = jdbc.queryForObject("select id::text from pharmacy_prescription_items where prescription_item_id = ?", String.class, itemId);

        // 10 units: FEFO takes all 6 from the earliest-expiring batch, then 4 from the later batch.
        var d1 = mvc.perform(post("/api/v1/pharmacy/prescriptions/" + pharmacyRx + "/dispense").with(pharmacist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeId\":\"%s\",\"lines\":[{\"prescriptionItemId\":\"%s\",\"quantity\":10}]}".formatted(store, line)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.lines.length()").value(2))
                .andExpect(jsonPath("$.data.lines[0].batchNumber").value("B-EARLY"))
                .andExpect(jsonPath("$.data.lines[0].quantity").value(6))
                .andExpect(jsonPath("$.data.lines[1].quantity").value(4))
                .andExpect(jsonPath("$.data.dispensation.totalAmount").value(20.00))
                .andReturn();
        String dispensationId = JsonPath.read(d1.getResponse().getContentAsString(), "$.data.dispensation.id");
        String lateLine = JsonPath.read(d1.getResponse().getContentAsString(), "$.data.lines[1].id");

        // Only 5 remain: asking for 6 is refused (no duplicate / over-dispensing).
        mvc.perform(post("/api/v1/pharmacy/prescriptions/" + pharmacyRx + "/dispense").with(pharmacist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeId\":\"%s\",\"lines\":[{\"prescriptionItemId\":\"%s\",\"quantity\":6}]}".formatted(store, line)))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("OVER_DISPENSE"));
        mvc.perform(post("/api/v1/pharmacy/prescriptions/" + pharmacyRx + "/dispense").with(pharmacist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeId\":\"%s\",\"lines\":[{\"prescriptionItemId\":\"%s\",\"quantity\":5}]}".formatted(store, line)))
                .andExpect(status().isCreated());
        mvc.perform(get("/api/v1/pharmacy/prescriptions/" + pharmacyRx).with(pharmacist()))
                .andExpect(jsonPath("$.data.prescription.status").value("DISPENSED"));
        mvc.perform(post("/api/v1/pharmacy/prescriptions/" + pharmacyRx + "/dispense").with(pharmacist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeId\":\"%s\",\"lines\":[{\"prescriptionItemId\":\"%s\",\"quantity\":1}]}".formatted(store, line)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRESCRIPTION_CLOSED"));

        // Return 2 units from the later batch: restocked and credited.
        mvc.perform(post("/api/v1/pharmacy/dispensations/" + dispensationId + "/returns").with(pharmacist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"lines\":[{\"dispensationLineId\":\"%s\",\"quantity\":2}],\"reason\":\"Patient discontinued\"}".formatted(lateLine)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.dispensation.status").value("PARTIALLY_RETURNED"));

        assertThat(jdbc.queryForObject("select quantity_on_hand from medicine_batches where id = ?::uuid", Integer.class, early)).isZero();
        assertThat(jdbc.queryForObject("select status from medicine_batches where id = ?::uuid", String.class, early)).isEqualTo("EXHAUSTED");
        assertThat(jdbc.queryForObject("select quantity_on_hand from medicine_batches where id = ?::uuid", Integer.class, late)).isEqualTo(20 - 4 - 5 + 2);
        // Ledger reconciles with on-hand quantity for every batch.
        Integer drift = jdbc.queryForObject("""
                select count(*) from medicine_batches b where b.store_id = ?::uuid and b.quantity_on_hand <>
                  (select coalesce(sum(t.quantity),0) from stock_transactions t where t.batch_id = b.id)""", Integer.class, store);
        assertThat(drift).isZero();
        // Every dispensed line produced exactly one billing charge, plus one credit for the return.
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key like 'charge:DISPENSE_LINE:%' and hospital_id = ?",
                Integer.class, HOSPITAL)).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where idempotency_key like 'charge:DISPENSE_RETURN:%' and hospital_id = ?",
                Integer.class, HOSPITAL)).isEqualTo(1);

        // Insufficient stock is reported clearly.
        UUID rx2 = UUID.randomUUID();
        UUID item2 = UUID.randomUUID();
        mvc.perform(post("/api/v1/pharmacy/internal/prescriptions").with(service()).header("Idempotency-Key", "prescription:" + rx2)
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"prescriptionId":"%s","prescriptionNumber":"RX-2026-000002","encounterId":"%s","patientId":"%s",
                                 "patientName":"Ravi","prescriberId":"%s","prescriberName":"Dr. Meera","issuedAt":"2026-11-06T05:00:00Z",
                                 "items":[{"prescriptionItemId":"%s","medicineId":"%s","medicineName":"Paracetamol 500","quantity":500}]}"""
                                .formatted(rx2, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), item2, PARACETAMOL)))
                .andExpect(status().isOk());
        String rx2Id = jdbc.queryForObject("select id::text from pharmacy_prescriptions where prescription_id = ?", String.class, rx2);
        String line2 = jdbc.queryForObject("select id::text from pharmacy_prescription_items where prescription_item_id = ?", String.class, item2);
        mvc.perform(post("/api/v1/pharmacy/prescriptions/" + rx2Id + "/dispense").with(pharmacist()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"storeId\":\"%s\",\"lines\":[{\"prescriptionItemId\":\"%s\",\"quantity\":500}]}".formatted(store, line2)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
    }
}
