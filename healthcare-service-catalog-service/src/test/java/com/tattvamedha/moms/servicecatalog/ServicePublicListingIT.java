package com.tattvamedha.moms.servicecatalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** Public listing of catalogue services: opt-in, hospital-scoped, audited; fees projection for services only. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class ServicePublicListingIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static JwtRequestPostProcessor user(UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString()).claim("roles", List.of("STAFF")))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor service() {
        return jwt().jwt(j -> j.subject("healthcare-consumer-service").claim("tokenType", "SERVICE"))
                .authorities(List.of(new SimpleGrantedAuthority("internal.service")));
    }

    private UUID service(String name, String type, String price) {
        UUID category = UUID.randomUUID();
        jdbc.update("insert into service_categories(id,tenant_id,hospital_id,code,name,created_at,updated_at) values (?,?,?,?, 'Consultations', now(), now())",
                category, TENANT, HOSPITAL, "C" + System.nanoTime() % 1_000_000);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into healthcare_services(id,tenant_id,hospital_id,code,name,category_id,service_type,description,base_price,tax_percent,created_at,updated_at)
                values (?,?,?,?,?,?,?, 'Patient description', ?::numeric, 18, now(), now())""",
                id, TENANT, HOSPITAL, "S" + System.nanoTime() % 1_000_000, name, category, type, price);
        return id;
    }

    @Test
    void optInListingAndFees() throws Exception {
        UUID consult = service("General consultation", "CONSULTATION", "500.00");
        UUID hidden = service("Bed charge", "BED_CHARGE", "2000.00");

        String empty = mvc.perform(get("/api/v1/healthcare-services/internal/discovery/services?hospitalIds=" + HOSPITAL).with(service()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(empty).isEqualTo("[]");

        mvc.perform(put("/api/v1/healthcare-services/public-listing").with(user(HOSPITAL, "healthcare.service.manage"))
                .contentType(MediaType.APPLICATION_JSON).content("[{\"serviceId\":\"" + consult + "\",\"listed\":true}]")).andExpect(status().isOk());
        String listed = mvc.perform(get("/api/v1/healthcare-services/internal/discovery/services?hospitalIds=" + HOSPITAL).with(service()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(listed).contains("General consultation").contains("590.00").doesNotContain("Bed charge");

        // Fees of a schedule's service, listed or not (no description for unlisted).
        String fees = mvc.perform(get("/api/v1/healthcare-services/internal/discovery/fees?serviceIds=" + hidden).with(service()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(fees).contains("2360.00").doesNotContain("Patient description");

        // Read-only staff cannot change; users cannot read internal projections; other hospitals' services refused.
        mvc.perform(put("/api/v1/healthcare-services/public-listing").with(user(HOSPITAL, "healthcare.service.read"))
                .contentType(MediaType.APPLICATION_JSON).content("[]")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/healthcare-services/internal/discovery/services?hospitalIds=" + HOSPITAL).with(user(HOSPITAL, "healthcare.service.manage")))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/healthcare-services/public-listing").with(user(UUID.randomUUID(), "healthcare.service.manage"))
                .contentType(MediaType.APPLICATION_JSON).content("[{\"serviceId\":\"" + consult + "\",\"listed\":false}]")).andExpect(status().is4xxClientError());
        assertThat(jdbc.queryForObject("select public_listed from healthcare_services where id=?", Boolean.class, consult)).isTrue();
    }
}
