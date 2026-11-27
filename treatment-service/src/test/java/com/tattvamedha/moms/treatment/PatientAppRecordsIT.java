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

    @Test
    void staffTokensCannotUseThePatientEndpoints() throws Exception {
        var staff = jwt().jwt(j -> j.subject(UUID.randomUUID().toString())).authorities(new SimpleGrantedAuthority("reports.read"));
        for (String path : LISTS) {
            mvc.perform(get(path).with(staff)).andExpect(status().isForbidden());
        }
    }
}
