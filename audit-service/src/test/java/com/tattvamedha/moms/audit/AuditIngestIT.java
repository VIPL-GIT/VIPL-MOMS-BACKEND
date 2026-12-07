package com.tattvamedha.moms.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class AuditIngestIT {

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

    @Test
    void idempotentIngestImmutableStoreAndPatientAccessLog() throws Exception {
        UUID event = UUID.randomUUID();
        UUID patient = UUID.randomUUID();
        String body = """
                {"eventId":"%s","sourceService":"healthcare-consumer-service","category":"CLINICAL_ACCESS","action":"PATIENT_VIEWED",
                 "entityType":"Patient","entityId":"%s","patientId":"%s","actorId":"%s","actorName":"dr.meera","occurredAt":"2026-11-06T06:00:00Z"}"""
                .formatted(event, patient, patient, UUID.randomUUID());
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/v1/audit/internal/events")
                            .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                                    .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service"))))
                            .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
        }
        assertThat(jdbc.queryForObject("select count(*) from audit_records where event_id = ?", Integer.class, event)).isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update("delete from audit_records where event_id = ?", event)).hasMessageContaining("append-only");

        mvc.perform(get("/api/v1/audit/patients/" + patient + "/access-log")
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                                        .claim("hospitalId", HOSPITAL.toString()))
                                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("audit.read")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].actorName").value("dr.meera"));
    }

    /** Scale update (6 Dec 2026): the cursor feed walks the whole trail newest first, with no gaps or repeats. */
    @Test
    void cursorFeedWalksEveryRowOnceNewestFirst() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID hospital = UUID.randomUUID();
        UUID patient = UUID.randomUUID();
        for (int i = 0; i < 7; i++) {
            // two rows share each time stamp, so the id breaks ties
            String at = "2026-11-0" + (1 + i / 2) + "T06:00:00Z";
            String body = """
                    {"eventId":"%s","sourceService":"healthcare-consumer-service","category":"CLINICAL_ACCESS","action":"PATIENT_VIEWED",
                     "entityType":"Patient","entityId":"%s","patientId":"%s","actorId":"%s","actorName":"synthetic","occurredAt":"%s"}"""
                    .formatted(UUID.randomUUID(), patient, patient, UUID.randomUUID(), at);
            mvc.perform(post("/api/v1/audit/internal/events")
                            .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                                    .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("internal.service"))))
                            .header("X-Tenant-Id", tenant.toString()).header("X-Hospital-Id", hospital.toString())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
        }
        var reader = tools.jackson.databind.json.JsonMapper.builder().build();
        java.util.List<String> seen = new java.util.ArrayList<>();
        java.util.List<String> times = new java.util.ArrayList<>();
        String cursor = "";
        int pages = 0;
        do {
            String json = mvc.perform(get("/api/v1/audit/records/feed").param("size", "3").param("cursor", cursor)
                            .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                                            .claim("hospitalId", hospital.toString()))
                                    .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("audit.read")))))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            var data = reader.readTree(json).path("data");
            data.path("content").forEach(r -> {
                seen.add(r.path("id").asString());
                times.add(r.path("occurredAt").asString());
            });
            cursor = data.path("nextCursor").asString("");
            pages++;
            assertThat(data.path("hasNext").asBoolean()).isEqualTo(!cursor.isEmpty());
        } while (!cursor.isEmpty() && pages < 10);
        assertThat(pages).isEqualTo(3);
        assertThat(seen).hasSize(7).doesNotHaveDuplicates();
        assertThat(times).isSortedAccordingTo(java.util.Comparator.reverseOrder());

        // Page-numbered search counts exactly below the cap (10,000) without counting the whole trail.
        mvc.perform(get("/api/v1/audit/records").param("size", "3").param("page", "1")
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                                        .claim("hospitalId", hospital.toString()))
                                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("audit.read")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(7))
                .andExpect(jsonPath("$.data.totalPages").value(3))
                .andExpect(jsonPath("$.data.totalCapped").value(false))
                .andExpect(jsonPath("$.data.content.length()").value(3));

        mvc.perform(get("/api/v1/audit/records/feed").param("cursor", "not-a-cursor")
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                                        .claim("hospitalId", hospital.toString()))
                                .authorities(List.of((GrantedAuthority) new SimpleGrantedAuthority("audit.read")))))
                .andExpect(status().is4xxClientError());
    }
}
