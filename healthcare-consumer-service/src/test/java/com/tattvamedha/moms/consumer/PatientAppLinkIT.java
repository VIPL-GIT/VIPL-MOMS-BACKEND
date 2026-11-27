package com.tattvamedha.moms.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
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

/**
 * MOMS Patient app: linking an app account to a hospital patient record (UHID + date of birth + code sent to the
 * mobile number on the hospital record), the internal "which patients may this account see" answer, and unlinking.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PatientAppLinkIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final String BASE = "/api/v1/healthcare-consumers/me";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean InternalServiceClient services;

    static JwtRequestPostProcessor app(UUID user) {
        return jwt().jwt(j -> j.subject(user.toString()))
                .authorities(new SimpleGrantedAuthority("patient.self.read"), new SimpleGrantedAuthority("patient.self.link"));
    }

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject("notification-service").claim("tokenType", "SERVICE"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
    }

    private UUID patient(UUID tenant, String uhid, String mobile) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO patients (id, tenant_id, uhid, first_name, last_name, gender, date_of_birth, mobile, status, created_at, updated_at)
                VALUES (?, ?, ?, 'Lakshmi', 'Devi', 'FEMALE', DATE '1990-04-12', ?, 'ACTIVE', now(), now())""", id, tenant, uhid, mobile);
        return id;
    }

    private static String linkBody(UUID tenant, String uhid, String dob) {
        return "{\"tenantId\":\"" + tenant + "\",\"uhid\":\"" + uhid + "\",\"dateOfBirth\":\"" + dob + "\"}";
    }

    @SuppressWarnings("unchecked")
    private String sentCode(UUID challengeId) {
        ArgumentCaptor<Object> body = ArgumentCaptor.forClass(Object.class);
        verify(services, org.mockito.Mockito.atLeastOnce()).post(eq("notification-service"), any(), any(), any(),
                eq("patient-link-" + challengeId), body.capture(), any());
        Map<String, Object> request = (Map<String, Object>) body.getValue();
        List<Map<String, String>> recipients = (List<Map<String, String>>) request.get("recipients");
        assertThat(recipients.get(0).get("destination")).isEqualTo("9876500011"); // the number on the hospital record
        return String.valueOf(((Map<String, Object>) request.get("commonVariables")).get("otp"));
    }

    @Test
    void linkReadAndUnlink() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        String uhid = "UH" + System.nanoTime() % 1_000_000;
        UUID patientId = patient(tenant, uhid, "9876500011");

        String res = mvc.perform(post(BASE + "/link-requests").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(tenant, uhid.toLowerCase(), "1990-04-12")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.maskedMobile").value("******0011"))
                .andReturn().getResponse().getContentAsString();
        UUID challenge = UUID.fromString(com.jayway.jsonpath.JsonPath.read(res, "$.data.challengeId"));
        String code = sentCode(challenge);
        assertThat(jdbc.queryForObject("select otp_hash from patient_link_challenges where id = ?", String.class, challenge))
                .hasSize(64).doesNotContain(code);

        String wrong = code.equals("000000") ? "111111" : "000000";
        mvc.perform(post(BASE + "/link-requests/" + challenge + "/verify").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + wrong + "\"}"))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("LINK_CODE_WRONG"));
        // Another account cannot use this challenge.
        mvc.perform(post(BASE + "/link-requests/" + challenge + "/verify").with(app(UUID.randomUUID())).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post(BASE + "/link-requests/" + challenge + "/verify").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.patientId").value(patientId.toString()))
                .andExpect(jsonPath("$.data.uhid").value(uhid));
        // A used code cannot link again.
        mvc.perform(post(BASE + "/link-requests/" + challenge + "/verify").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + code + "\"}"))
                .andExpect(jsonPath("$.code").value("LINK_CODE_EXPIRED"));

        mvc.perform(get(BASE + "/patients").with(app(user))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.data[0].displayName").value("Lakshmi Devi"));
        mvc.perform(get("/internal/app-accounts/" + user + "/patients").with(service())).andExpect(status().isOk())
                .andExpect(jsonPath("$.patients[0].patientId").value(patientId.toString()))
                .andExpect(jsonPath("$.patients[0].tenantId").value(tenant.toString()));
        mvc.perform(get("/internal/patients/" + patientId + "/app-accounts").with(service())).andExpect(status().isOk())
                .andExpect(jsonPath("$.userIds[0]").value(user.toString()));
        // The internal answers are for services only.
        mvc.perform(get("/internal/app-accounts/" + user + "/patients").with(app(user))).andExpect(status().isForbidden());

        mvc.perform(delete(BASE + "/patients/" + patientId).with(app(user))).andExpect(status().isOk());
        mvc.perform(get(BASE + "/patients").with(app(user))).andExpect(jsonPath("$.data.length()").value(0));
        mvc.perform(get("/internal/app-accounts/" + user + "/patients").with(service()))
                .andExpect(jsonPath("$.patients.length()").value(0));
    }

    @Test
    void wrongDetailsRevealNothingAndAreRateLimited() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        String uhid = "UR" + System.nanoTime() % 1_000_000;
        patient(tenant, uhid, "9876500011");

        // Wrong date of birth and unknown UHID: the same code and message.
        String a = mvc.perform(post(BASE + "/link-requests").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(tenant, uhid, "1991-01-01")))
                .andExpect(status().is4xxClientError()).andExpect(jsonPath("$.code").value("LINK_NOT_VERIFIED"))
                .andReturn().getResponse().getContentAsString();
        String b = mvc.perform(post(BASE + "/link-requests").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(tenant, "NOPE-" + uhid, "1990-04-12")))
                .andExpect(jsonPath("$.code").value("LINK_NOT_VERIFIED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(com.jayway.jsonpath.JsonPath.<String>read(a, "$.message"))
                .isEqualTo(com.jayway.jsonpath.JsonPath.<String>read(b, "$.message"));

        for (int i = 0; i < 3; i++) {
            mvc.perform(post(BASE + "/link-requests").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                    .content(linkBody(tenant, uhid, "1980-01-0" + (i + 1))));
        }
        // Five tries used this hour: even the correct details are refused now.
        mvc.perform(post(BASE + "/link-requests").with(app(user)).contentType(MediaType.APPLICATION_JSON)
                        .content(linkBody(tenant, uhid, "1990-04-12")))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("LINK_RATE_LIMITED"));
    }

    @Test
    void staffTokensWithoutTheAppPermissionsAreRefused() throws Exception {
        mvc.perform(get(BASE + "/patients").with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()))
                        .authorities(new SimpleGrantedAuthority("healthcare.consumer.read"))))
                .andExpect(status().isForbidden());
    }
}
