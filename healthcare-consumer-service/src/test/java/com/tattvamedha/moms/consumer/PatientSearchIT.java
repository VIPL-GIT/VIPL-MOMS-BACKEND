package com.tattvamedha.moms.consumer;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Patient list and search on the index-backed SQL paths (Phase 6 performance): multi-word names, mobile, MRN,
 * hospital isolation, status filter, sort, paging and the capped total for very large lists.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PatientSearchIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID OTHER_HOSPITAL = UUID.randomUUID();
    static final UUID BIG_HOSPITAL = UUID.randomUUID();
    static final String P = "/api/v1/healthcare-consumers/patients";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static JwtRequestPostProcessor staff(UUID hospital) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString()).claim("roles", List.of("RECEPTIONIST")))
                .authorities(new SimpleGrantedAuthority("healthcare.consumer.read"));
    }

    private void patient(UUID hospital, int n, String first, String last, String mobile, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO patients (id, tenant_id, uhid, first_name, last_name, gender, mobile, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'FEMALE', ?, ?, now(), now())""", id, TENANT, "UHS" + hospital.toString().substring(0, 4) + n,
                first, last, mobile, status);
        jdbc.update("""
                INSERT INTO patient_registrations (id, tenant_id, hospital_id, patient_id, mrn, registration_type, registered_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'OPD', now() - (? * interval '1 minute'), now(), now())""",
                UUID.randomUUID(), TENANT, hospital, id, "SRC" + n, n);
    }

    @BeforeAll
    void seed() {
        patient(HOSPITAL, 1, "Priya", "Naidu", "9849000001", "ACTIVE");
        patient(HOSPITAL, 2, "Priya", "Sharma", "9849000002", "ACTIVE");
        patient(HOSPITAL, 3, "Ravi", "Naidu", "9849000003", "INACTIVE");
        patient(HOSPITAL, 4, "Anjali", "Priyadarshini", "9700011111", "ACTIVE");
        patient(OTHER_HOSPITAL, 5, "Priya", "Naidu", "9849000005", "ACTIVE");
        // 10,050 registrations: more than the exact-count cap.
        jdbc.update("""
                WITH p AS (INSERT INTO patients (id, tenant_id, uhid, first_name, last_name, gender, status, created_at, updated_at)
                           SELECT gen_random_uuid(), ?, 'BIG' || g, 'Bulk', 'Patient', 'MALE', 'ACTIVE', now(), now()
                           FROM generate_series(1, 10050) g RETURNING id, uhid)
                INSERT INTO patient_registrations (id, tenant_id, hospital_id, patient_id, mrn, registration_type, registered_at, created_at, updated_at)
                SELECT gen_random_uuid(), ?, ?, p.id, 'B' || p.uhid, 'OPD', now(), now(), now() FROM p""", TENANT, TENANT, BIG_HOSPITAL);
    }

    @Test
    void everyWordMustMatchAndOnlyThisHospitalIsSearched() throws Exception {
        mvc.perform(get(P).param("q", "priya naidu").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].mrn").value("SRC1"));
        // "priya" also matches inside "Priyadarshini"; newest registration first.
        mvc.perform(get(P).param("q", "PRIYA").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[0].mrn").value("SRC1"))
                .andExpect(jsonPath("$.data.content[2].mrn").value("SRC4"));
    }

    @Test
    void mobileAndMrnSearchUseTheDigitPath() throws Exception {
        mvc.perform(get(P).param("q", "9849000003").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].patient.firstName").value("Ravi"));
        mvc.perform(get(P).param("q", "src2").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].patient.lastName").value("Sharma"));
        // Partial mobile matches three patients here, never the other hospital's.
        mvc.perform(get(P).param("q", "98490000").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3));
    }

    @Test
    void statusFilterSortAndPaging() throws Exception {
        mvc.perform(get(P).param("q", "naidu").param("status", "INACTIVE").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].patient.firstName").value("Ravi"));
        mvc.perform(get(P).param("sort", "patient.firstName,asc").param("size", "2").param("page", "1").with(staff(HOSPITAL)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(4))
                .andExpect(jsonPath("$.data.totalCapped").value(false))
                .andExpect(jsonPath("$.data.content[0].patient.firstName").value("Priya"))
                .andExpect(jsonPath("$.data.last").value(true));
        // Wildcards in the search text are literal, not patterns.
        mvc.perform(get(P).param("q", "%").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void nameSearchFollowsRenamesAndMergesMadeAnywhere() throws Exception {
        UUID id = UUID.randomUUID();
        UUID survivor = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO patients (id, tenant_id, uhid, first_name, last_name, gender, status, created_at, updated_at)
                VALUES (?, ?, 'UHREN1', 'Gopal', 'Varma', 'MALE', 'ACTIVE', now(), now()),
                       (?, ?, 'UHREN2', 'Gopalakrishna', 'Murthy', 'MALE', 'ACTIVE', now(), now())""", id, TENANT, survivor, TENANT);
        UUID reg = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO patient_registrations (id, tenant_id, hospital_id, patient_id, mrn, registration_type, registered_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'RENMRN', 'OPD', now(), now(), now())""", reg, TENANT, HOSPITAL, id);
        // The search text is filled by the database when the registration is created...
        mvc.perform(get(P).param("q", "gopal varma").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));
        // ...follows a rename made by any path (here plain SQL, as a data fix would)...
        jdbc.update("UPDATE patients SET first_name = 'Govind', updated_at = now() WHERE id = ?", id);
        mvc.perform(get(P).param("q", "gopal varma").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get(P).param("q", "govind").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].patient.firstName").value("Govind"));
        // ...and a registration moved to another patient (merge) takes the survivor's name and UHID.
        jdbc.update("UPDATE patient_registrations SET patient_id = ? WHERE id = ?", survivor, reg);
        mvc.perform(get(P).param("q", "murthy").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].mrn").value("RENMRN"));
        mvc.perform(get(P).param("q", "govind").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
        // UHID words still match.
        mvc.perform(get(P).param("q", "uhren").with(staff(HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void veryLargeListsReportACappedTotal() throws Exception {
        mvc.perform(get(P).param("size", "50").with(staff(BIG_HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(10000))
                .andExpect(jsonPath("$.data.totalCapped").value(true))
                .andExpect(jsonPath("$.data.content.length()").value(50))
                .andExpect(jsonPath("$.data.last").value(false));
        mvc.perform(get(P).param("q", "bulk").param("size", "5").with(staff(BIG_HOSPITAL))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCapped").value(true))
                .andExpect(jsonPath("$.data.hasNext").value(true));
    }
}
