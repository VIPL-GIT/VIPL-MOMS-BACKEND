package com.tattvamedha.moms.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Hospital setting for one- or two-person approval of requisitions and purchase orders, against real PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class ProcurementApprovalIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static JwtRequestPostProcessor user(UUID subject, String... authorities) {
        return jwt().jwt(j -> j.subject(subject.toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()).claim("username", "store-keeper").claim("roles", List.of("STAFF")))
                .authorities(java.util.Arrays.stream(authorities)
                        .map(a -> (org.springframework.security.core.GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    /** One store keeper who may raise and approve (a small hospital); the default still needs a second person. */
    static final UUID KEEPER_ID = UUID.randomUUID();
    static final JwtRequestPostProcessor KEEPER = user(KEEPER_ID, "inventory.master.manage", "inventory.read", "inventory.procurement.manage",
            "inventory.requisition.create", "inventory.procurement.approve");
    static final JwtRequestPostProcessor ADMIN = user(UUID.randomUUID(), "hospital.report-verification.manage");

    private String create(String path, String body) throws Exception {
        String json = mvc.perform(post(path).with(KEEPER).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.data.id");
    }

    private void setting(String area, boolean twoPeople, String reason) throws Exception {
        mvc.perform(put("/api/v1/inventory/settings/second-person/" + area).with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"secondPersonRequired\":%s,\"reason\":\"%s\"}".formatted(twoPeople, reason)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.secondPersonRequired").value(twoPeople));
    }

    private static String code(String prefix) {
        return prefix + System.nanoTime() % 1_000_000;
    }

    @Test
    void requisitionsAndPurchaseOrdersFollowTheHospitalSetting() throws Exception {
        String supplier = create("/api/v1/inventory/suppliers", "{\"code\":\"%s\",\"name\":\"TEST Supplier\"}".formatted(code("SUP")));
        String store = create("/api/v1/inventory/stores", "{\"code\":\"%s\",\"name\":\"TEST store\"}".formatted(code("ST")));
        String item = create("/api/v1/inventory/items", """
                {"code":"%s","name":"Gauze roll","category":"CONSUMABLE","unitOfMeasure":"ROLL","reorderLevel":10,"gstPercent":12}""".formatted(code("IT")));
        String requisitionBody = "{\"storeId\":\"%s\",\"justification\":\"Monthly stock\",\"lines\":[{\"itemId\":\"%s\",\"quantity\":5}]}".formatted(store, item);
        String orderBody = "{\"supplierId\":\"%s\",\"storeId\":\"%s\",\"lines\":[{\"itemId\":\"%s\",\"quantity\":5,\"unitPrice\":20}]}".formatted(supplier, store, item);

        // Default: two people. The keeper cannot approve what they raised.
        mvc.perform(get("/api/v1/inventory/settings/second-person/requisition").with(KEEPER)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.secondPersonRequired").value(true)).andExpect(jsonPath("$.data.configured").value(false));
        String req1 = create("/api/v1/inventory/requisitions", requisitionBody);
        mvc.perform(post("/api/v1/inventory/requisitions/" + req1 + "/decision").with(KEEPER).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL_NOT_ALLOWED"));
        String po1 = JsonPath.read(mvc.perform(post("/api/v1/inventory/purchase-orders").with(KEEPER).contentType(MediaType.APPLICATION_JSON).content(orderBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data.order.id");
        mvc.perform(post("/api/v1/inventory/purchase-orders/" + po1 + "/approve").with(KEEPER))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL_NOT_ALLOWED"));

        // Only the setting permission may change it, and not without a reason.
        mvc.perform(put("/api/v1/inventory/settings/second-person/requisition").with(KEEPER).contentType(MediaType.APPLICATION_JSON)
                .content("{\"secondPersonRequired\":false,\"reason\":\"One store keeper\"}")).andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/inventory/settings/second-person/requisition").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
                .content("{\"secondPersonRequired\":false,\"reason\":\" \"}")).andExpect(status().is4xxClientError());

        // One person for requisitions only: the requisition can be self-approved, the purchase order still cannot.
        setting("requisition", false, "One store keeper at this hospital");
        mvc.perform(post("/api/v1/inventory/requisitions/" + req1 + "/decision").with(KEEPER).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true,\"remarks\":\"Checked stock\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("APPROVED"));
        mvc.perform(post("/api/v1/inventory/purchase-orders/" + po1 + "/approve").with(KEEPER))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL_NOT_ALLOWED"));

        // Purchase orders too ("purchase-order" in the address).
        setting("purchase-order", false, "One store keeper at this hospital");
        mvc.perform(post("/api/v1/inventory/purchase-orders/" + po1 + "/approve").with(KEEPER))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.order.status").value("APPROVED"));

        // Audit: the two setting changes and the two same-person approvals are recorded.
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%REPORT_VERIFICATION_SETTING_CHANGED%'"
                + " and hospital_id = ?", Integer.class, HOSPITAL)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where payload::text like '%same person (hospital allows one-person approval)%'"
                + " and hospital_id = ?", Integer.class, HOSPITAL)).isEqualTo(2);

        // Back to two people: refused again.
        setting("requisition", true, "Second store keeper joined");
        String req2 = create("/api/v1/inventory/requisitions", requisitionBody);
        mvc.perform(post("/api/v1/inventory/requisitions/" + req2 + "/decision").with(KEEPER).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approve\":true}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SELF_APPROVAL_NOT_ALLOWED"));
        mvc.perform(get("/api/v1/inventory/settings/second-person/unknown").with(KEEPER)).andExpect(status().isNotFound());
    }
}
