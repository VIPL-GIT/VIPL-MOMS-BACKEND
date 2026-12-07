package com.tattvamedha.moms.radiology;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** Imaging work counts for the role dashboard (6 Dec 2026): per status, per hospital, "today" in hospital time. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class DashboardStatsIT {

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
    static final UUID OTHER = UUID.randomUUID();
    static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    void order(UUID hospital, String status, Instant scheduledAt, Instant verifiedAt) {
        jdbc.update("""
                INSERT INTO imaging_orders (id, tenant_id, hospital_id, clinical_order_id, clinical_order_number, encounter_id, patient_id,
                  patient_name, service_id, service_name, priority, status, ordered_at, scheduled_at, verified_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'Synthetic patient', ?, 'X-ray Chest PA', 'ROUTINE', ?, now(), ?, ?, now(), now())""",
                UUID.randomUUID(), TENANT, hospital, UUID.randomUUID(), "CO-" + (System.nanoTime() % 1_000_000), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), status, scheduledAt == null ? null : Timestamp.from(scheduledAt),
                verifiedAt == null ? null : Timestamp.from(verifiedAt));
    }

    @Test
    void countsImagingWorkPerStatusForOneHospital() throws Exception {
        Instant todayNoon = LocalDate.now(ZONE).atTime(12, 0).atZone(ZONE).toInstant();
        Instant yesterday = todayNoon.minusSeconds(86_400);
        order(HOSPITAL, "ORDERED", null, null);
        order(HOSPITAL, "SCHEDULED", todayNoon, null);
        order(HOSPITAL, "SCHEDULED", yesterday, null);
        order(HOSPITAL, "IN_PROGRESS", todayNoon, null);
        order(HOSPITAL, "PERFORMED", todayNoon, null);
        order(HOSPITAL, "PERFORMED", todayNoon, null);
        order(HOSPITAL, "REPORTED", todayNoon, null);
        order(HOSPITAL, "VERIFIED", todayNoon, todayNoon);
        order(HOSPITAL, "VERIFIED", yesterday, yesterday);
        order(OTHER, "PERFORMED", todayNoon, null);

        var service = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
        mvc.perform(get("/api/v1/radiology/internal/stats").with(service)
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ordered").value(1))
                .andExpect(jsonPath("$.data.scheduled").value(2))
                .andExpect(jsonPath("$.data.scheduledToday").value(1))
                .andExpect(jsonPath("$.data.inProgress").value(1))
                .andExpect(jsonPath("$.data.awaitingReport").value(2))
                .andExpect(jsonPath("$.data.awaitingVerification").value(1))
                .andExpect(jsonPath("$.data.verifiedToday").value(1));

        mvc.perform(get("/api/v1/radiology/internal/stats").with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString()).claim("hospitalId", HOSPITAL.toString()))
                        .authorities(new SimpleGrantedAuthority("radiology.read"))))
                .andExpect(status().isForbidden());
    }
}
