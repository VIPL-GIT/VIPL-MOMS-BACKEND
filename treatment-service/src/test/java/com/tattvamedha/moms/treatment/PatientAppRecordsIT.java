package com.tattvamedha.moms.treatment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.selfservice.PatientSelfAccess;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * MOMS Patient app read endpoints of this service: the SQL runs against the real migrated schema, results are
 * paged, records outside the account's links are not found, and staff tokens cannot use them.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PatientAppRecordsIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final List<String> LISTS = List.of(
            "/api/v1/treatments/me/prescriptions",
            "/api/v1/treatments/me/visits");
    static final List<String> DETAILS = List.of();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean PatientSelfAccess access;

    @Test
    void listsArePagedAndScopedToLinkedPatients() throws Exception {
        var link = new PatientSelfAccess.Link(UUID.randomUUID(), UUID.randomUUID());
        when(access.select(any())).thenReturn(List.of(link));
        when(access.links()).thenReturn(List.of(link));
        var app = jwt().jwt(j -> j.subject(UUID.randomUUID().toString())).authorities(new SimpleGrantedAuthority("patient.self.read"));
        for (String path : LISTS) {
            mvc.perform(get(path).param("page", "0").param("size", "500").with(app))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content.length()").value(0))
                    .andExpect(jsonPath("$.data.size").value(100)); // page size is capped
        }
        // A record that is not one of the account's patients is simply not found.
        for (String path : DETAILS) {
            mvc.perform(get(path.formatted(UUID.randomUUID())).with(app)).andExpect(status().isNotFound());
        }
        // No links at all: empty pages, not errors.
        when(access.select(any())).thenReturn(List.of());
        for (String path : LISTS) {
            mvc.perform(get(path).with(app)).andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(0));
        }
        // Asking for a patient that is not linked: 404 from the access check.
        when(access.select(any())).thenThrow(new ResourceNotFoundException("PATIENT_NOT_FOUND", "not linked"));
        for (String path : LISTS) {
            mvc.perform(get(path).param("patientId", UUID.randomUUID().toString()).with(app)).andExpect(status().isNotFound());
        }
    }

    /** Local QA 5 Dec 2026: the patient's consultation list had an empty Department column and no diagnosis. */
    @Test
    void visitsShowTheDepartmentAndTheDiagnosisOnceCompleted() throws Exception {
        UUID tenant = UUID.randomUUID(), patient = UUID.randomUUID(), hospital = UUID.randomUUID();
        UUID done = UUID.randomUUID(), open = UUID.randomUUID();
        String enc = """
                INSERT INTO encounters (id, tenant_id, hospital_id, encounter_number, patient_id, patient_name, encounter_type, status,
                  department_id, department_name, doctor_id, doctor_name, started_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'QA Patient', 'OPD', ?, ?, 'General Medicine', ?, 'QA Doctor', now() - ?::interval, now(), now())""";
        jdbc.update(enc, done, tenant, hospital, "ENC-IT-" + done.toString().substring(0, 8), patient, "COMPLETED", UUID.randomUUID(), UUID.randomUUID(), "2 days");
        jdbc.update(enc, open, tenant, hospital, "ENC-IT-" + open.toString().substring(0, 8), patient, "IN_PROGRESS", UUID.randomUUID(), UUID.randomUUID(), "1 hour");
        String dx = """
                INSERT INTO diagnoses (id, tenant_id, hospital_id, encounter_id, patient_id, description, diagnosis_type, primary_diagnosis, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now())""";
        jdbc.update(dx, UUID.randomUUID(), tenant, hospital, done, patient, "Viral fever", "FINAL", true, "ACTIVE");
        jdbc.update(dx, UUID.randomUUID(), tenant, hospital, done, patient, "Dehydration", "PROVISIONAL", false, "ACTIVE");
        jdbc.update(dx, UUID.randomUUID(), tenant, hospital, done, patient, "Dengue", "DIFFERENTIAL", false, "ACTIVE");
        jdbc.update(dx, UUID.randomUUID(), tenant, hospital, done, patient, "Typed by mistake", "FINAL", false, "ENTERED_IN_ERROR");
        jdbc.update(dx, UUID.randomUUID(), tenant, hospital, done, patient, "Replaced by a correction", "FINAL", false, "SUPERSEDED");
        jdbc.update(dx, UUID.randomUUID(), tenant, hospital, open, patient, "Not yet released", "PROVISIONAL", true, "ACTIVE");

        var link = new PatientSelfAccess.Link(patient, tenant);
        when(access.select(any())).thenReturn(List.of(link));
        var app = jwt().jwt(j -> j.subject(UUID.randomUUID().toString())).authorities(new SimpleGrantedAuthority("patient.self.read"));
        mvc.perform(get("/api/v1/treatments/me/visits").with(app))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.content[0].status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.content[0].departmentName").value("General Medicine"))
                .andExpect(jsonPath("$.data.content[0].diagnosis").doesNotExist())
                .andExpect(jsonPath("$.data.content[1].departmentName").value("General Medicine"))
                .andExpect(jsonPath("$.data.content[1].diagnosis").value("Viral fever; Dehydration"));
    }

    @Test
    void staffTokensCannotUseThePatientEndpoints() throws Exception {
        var staff = jwt().jwt(j -> j.subject(UUID.randomUUID().toString())).authorities(new SimpleGrantedAuthority("reports.read"));
        for (String path : LISTS) {
            mvc.perform(get(path).with(staff)).andExpect(status().isForbidden());
        }
    }
}
