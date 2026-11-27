package com.tattvamedha.moms.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Phase 10: this service's timeline source runs against the migrated schema (patient and clinician modes, every
 * filter) and is closed to user tokens.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class HistorySourceIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("MOMS_IT_DB_USER", "postgres"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("MOMS_IT_DB_PASSWORD", "postgres"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final String PATH = "/api/v1/appointments/internal/history/events";

    @Autowired MockMvc mvc;

    @Test
    void timelineQueriesRunForPatientsAndCliniciansAndAreServiceOnly() throws Exception {
        var service = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service")));
        for (String q : List.of("?patientId=" + UUID.randomUUID() + "&patientId=" + UUID.randomUUID() + "&hospitalId=" + HOSPITAL,
                "?actorId=" + UUID.randomUUID() + "&hospitalId=" + HOSPITAL + "&hospitalId=" + UUID.randomUUID(),
                "?patientId=" + UUID.randomUUID() + "&hospitalId=" + HOSPITAL + "&from=2026-01-01T00:00:00Z&to=2027-01-01T00:00:00Z"
                        + "&categories=APPOINTMENT,BILLING,DOCUMENT,MEDICATION,INVESTIGATION,ADMISSION&encounterId=" + UUID.randomUUID()
                        + "&patientAudience=true&limit=5")) {
            mvc.perform(get(PATH + q).with(service).header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.events").isArray());
        }
        var staff = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString()))
                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("appointment.read")));
        mvc.perform(get(PATH + "?patientId=" + UUID.randomUUID() + "&hospitalId=" + HOSPITAL).with(staff))
                .andExpect(status().isForbidden());
        assertThat(PATH).contains("/internal/");
    }
}
