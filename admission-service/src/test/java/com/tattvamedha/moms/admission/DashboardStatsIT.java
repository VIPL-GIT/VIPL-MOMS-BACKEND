package com.tattvamedha.moms.admission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.jayway.jsonpath.JsonPath;
import java.util.Arrays;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Bed readiness figures for the role dashboard (6 Dec 2026): a bed counts as ready only when it is in service,
 * clean and free; occupied, cleaning, maintenance and blocked beds never count, and other hospitals never mix in.
 */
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
    static final UUID OTHER_HOSPITAL = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static String code() {
        return "S" + (System.nanoTime() % 1_000_000);
    }

    UUID ward(UUID hospital, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO wards (id, tenant_id, hospital_id, code, name, ward_type, tariff_class, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'GENERAL', 'GENERAL', now(), now())""", id, TENANT, hospital, code(), name);
        return id;
    }

    UUID bed(UUID hospital, UUID ward, String housekeeping, boolean active) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO ward_beds (id, tenant_id, hospital_id, ward_id, bed_id, bed_number, housekeeping_status, active, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, now(), now())""", id, TENANT, hospital, ward, UUID.randomUUID(), code(), housekeeping, active);
        return id;
    }

    void occupy(UUID hospital, UUID ward, UUID bed, boolean released) {
        UUID admission = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO admissions (id, tenant_id, hospital_id, admission_number, patient_id, patient_name, admission_type,
                  admission_source, admitting_doctor_id, admitting_doctor_name, attending_doctor_id, attending_doctor_name,
                  department_id, ward_id, admitted_at, provisional_diagnosis, created_at, updated_at, current_bed_id)
                VALUES (?, ?, ?, ?, ?, 'Synthetic patient', 'ELECTIVE', 'OPD', ?, 'Dr A', ?, 'Dr A', ?, ?, now(), 'Observation',
                  now(), now(), ?)""", admission, TENANT, hospital, "ADM-" + code(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), ward, bed);
        jdbc.update("""
                INSERT INTO bed_occupancies (id, tenant_id, hospital_id, admission_id, ward_bed_id, occupied_at, released_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, now() - interval '2 hours', ?, now(), now())""", UUID.randomUUID(), TENANT, hospital, admission, bed,
                released ? java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(60)) : null);
    }

    @Test
    void readyBedsAreCleanFreeAndInServiceOnly() throws Exception {
        UUID general = ward(HOSPITAL, "A General");
        UUID icu = ward(HOSPITAL, "B ICU");
        bed(HOSPITAL, general, "READY", true);                       // ready
        UUID freedAgain = bed(HOSPITAL, general, "READY", true);     // ready (earlier patient left)
        occupy(HOSPITAL, general, freedAgain, true);
        UUID taken = bed(HOSPITAL, general, "READY", true);          // occupied
        occupy(HOSPITAL, general, taken, false);
        bed(HOSPITAL, icu, "CLEANING", true);
        bed(HOSPITAL, icu, "MAINTENANCE", true);
        bed(HOSPITAL, icu, "BLOCKED", true);
        bed(HOSPITAL, icu, "READY", false);                          // out of service: not counted at all
        UUID elsewhere = ward(OTHER_HOSPITAL, "Elsewhere");
        bed(OTHER_HOSPITAL, elsewhere, "READY", true);

        var service = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE"))
                .authorities(new SimpleGrantedAuthority("internal.service"));
        mvc.perform(get("/api/v1/admissions/internal/stats").with(service)
                        .header("X-Tenant-Id", TENANT.toString()).header("X-Hospital-Id", HOSPITAL.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalBeds").value(6))
                .andExpect(jsonPath("$.data.occupiedBeds").value(1))
                .andExpect(jsonPath("$.data.bedsReady").value(2))
                .andExpect(jsonPath("$.data.bedsCleaning").value(1))
                .andExpect(jsonPath("$.data.bedsMaintenance").value(1))
                .andExpect(jsonPath("$.data.bedsBlocked").value(1))
                .andExpect(jsonPath("$.data.wards.length()").value(2))
                .andExpect(jsonPath("$.data.wards[0].wardName").value("A General"))
                .andExpect(jsonPath("$.data.wards[0].beds").value(3))
                .andExpect(jsonPath("$.data.wards[0].occupied").value(1))
                .andExpect(jsonPath("$.data.wards[0].ready").value(2))
                .andExpect(jsonPath("$.data.wards[1].ready").value(0))
                .andExpect(jsonPath("$.data.wards[1].notReady").value(3));

        // Staff cannot call the internal statistics directly.
        mvc.perform(get("/api/v1/admissions/internal/stats").with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString()).claim("hospitalId", HOSPITAL.toString()))
                        .authorities(new SimpleGrantedAuthority("admission.read"))))
                .andExpect(status().isForbidden());
    }
}
