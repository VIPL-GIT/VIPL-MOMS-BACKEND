package com.tattvamedha.moms.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import java.time.Instant;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Mock payment gateway: one live intent per appointment, owner-only completion, retry after failure, idempotent refund, expiry. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PaymentIntentIT {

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
    @MockitoBean PatientSelfAccess access;

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
    }

    static JwtRequestPostProcessor patient(UUID user) {
        return jwt().jwt(j -> j.subject(user.toString())).authorities(new SimpleGrantedAuthority("patient.self.book"));
    }

    private String create(UUID appointment, UUID user, Instant expires) throws Exception {
        String body = """
                {"appointmentId":"%s","patientId":"%s","userId":"%s","amount":590.00,"description":"Consultation APT-1","expiresAt":"%s"}"""
                .formatted(appointment, UUID.randomUUID(), user, expires);
        var r = mvc.perform(post("/api/v1/billing/internal/payment-intents").with(service())
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CREATED")).andReturn();
        return JsonPath.read(r.getResponse().getContentAsString(), "$.intentId");
    }

    @Test
    void mockGatewayLifecycle() throws Exception {
        UUID user = UUID.randomUUID();
        UUID appointment = UUID.randomUUID();
        when(access.currentUser()).thenReturn(user);
        String id = create(appointment, user, Instant.now().plusSeconds(600));
        // A second request for the same appointment returns the same intent (never two charges).
        assertThat(create(appointment, user, Instant.now().plusSeconds(600))).isEqualTo(id);

        // Someone else's account cannot see or complete it.
        when(access.currentUser()).thenReturn(UUID.randomUUID());
        mvc.perform(post("/api/v1/billing/payments/me/" + id + "/mock-complete").with(patient(UUID.randomUUID()))
                .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"SUCCESS\"}")).andExpect(status().isNotFound());
        when(access.currentUser()).thenReturn(user);

        // Declined, then retried successfully; repeating success changes nothing.
        mvc.perform(post("/api/v1/billing/payments/me/" + id + "/mock-complete").with(patient(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"FAILURE\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("FAILED"));
        mvc.perform(post("/api/v1/billing/payments/me/" + id + "/mock-complete").with(patient(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("SUCCEEDED"));
        mvc.perform(post("/api/v1/billing/payments/me/" + id + "/mock-complete").with(patient(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"FAILURE\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("SUCCEEDED"));
        mvc.perform(get("/api/v1/billing/internal/payment-intents/" + id).with(service()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reference").exists());

        // Refund is idempotent; patients cannot call the internal endpoints.
        mvc.perform(post("/api/v1/billing/internal/payment-intents/" + id + "/refund").with(patient(user))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/billing/internal/payment-intents/" + id + "/refund").with(service())
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Cancelled\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUNDED"));
        mvc.perform(post("/api/v1/billing/internal/payment-intents/" + id + "/refund").with(service())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUNDED"));
        assertThat(jdbc.queryForObject("select count(*) from payment_intents where appointment_id = ?", Integer.class, appointment)).isEqualTo(1);

        // An expired intent cannot be paid.
        UUID other = UUID.randomUUID();
        String expired = create(other, user, Instant.now().plusSeconds(600));
        jdbc.update("update payment_intents set expires_at = now() - interval '1 minute' where id = ?::uuid", expired);
        mvc.perform(post("/api/v1/billing/payments/me/" + expired + "/mock-complete").with(patient(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("PAYMENT_EXPIRED"));
        // An unpaid intent cannot be refunded.
        String unpaid = create(UUID.randomUUID(), user, Instant.now().plusSeconds(600));
        mvc.perform(post("/api/v1/billing/internal/payment-intents/" + unpaid + "/refund").with(service())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is4xxClientError());
    }
}
