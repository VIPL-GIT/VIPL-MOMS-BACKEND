package com.tattvamedha.moms.consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.files.FileReferenceClient;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Patient photograph: attach to the central file store, replace (old one retired), remove, and permission checks. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class PatientPhotoIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @MockitoBean FileReferenceClient fileRefs;

    static JwtRequestPostProcessor user(String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString())
                        .claim("hospitalId", HOSPITAL.toString())
                        .claim("username", "tst-rec-01")
                        .claim("roles", List.of("RECEPTIONIST")))
                .authorities(Arrays.stream(authorities).map(a -> (GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static JwtRequestPostProcessor staff() {
        return user("healthcare.consumer.read", "healthcare.consumer.create", "healthcare.consumer.update");
    }

    private String register() throws Exception {
        String mobile = "9" + String.format("%09d", java.util.concurrent.ThreadLocalRandom.current().nextInt(1_000_000_000));
        String body = mvc.perform(post("/api/v1/healthcare-consumers/patients").with(staff())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"patient":{"firstName":"Test","lastName":"Photo","gender":"FEMALE","dateOfBirth":"1991-02-03",
                                 "mobile":"%s","city":"Kadapa","state":"Andhra Pradesh","postalCode":"516001"},
                                 "registrationType":"OPD"}""".formatted(mobile)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.patient.id");
    }

    private static String photo(UUID fileId) {
        return "{\"fileId\":\"" + fileId + "\"}";
    }

    @Test
    void setReplaceAndRemovePhoto() throws Exception {
        String patientId = register();
        UUID pid = UUID.fromString(patientId);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        mvc.perform(put("/api/v1/healthcare-consumers/patients/{id}/photo", patientId).with(staff())
                        .contentType(MediaType.APPLICATION_JSON).content(photo(first)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PATIENT_PHOTO_UPDATED"))
                .andExpect(jsonPath("$.data.patient.photoFileId").value(first.toString()));
        verify(fileRefs).attach(any(), eq(first), eq("PATIENT_PHOTO"), eq(pid));
        verify(fileRefs, never()).retire(any(), any(), any());

        mvc.perform(put("/api/v1/healthcare-consumers/patients/{id}/photo", patientId).with(staff())
                        .contentType(MediaType.APPLICATION_JSON).content(photo(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.patient.photoFileId").value(second.toString()));
        verify(fileRefs).attach(any(), eq(second), eq("PATIENT_PHOTO"), eq(pid));
        verify(fileRefs).retire(any(), eq(first), eq(pid));

        mvc.perform(delete("/api/v1/healthcare-consumers/patients/{id}/photo", patientId).with(staff()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("PATIENT_PHOTO_REMOVED"))
                .andExpect(jsonPath("$.data.patient.photoFileId").doesNotExist());
        verify(fileRefs).retire(any(), eq(second), eq(pid));
    }

    @Test
    void refusedWithoutPermissionOrWhenStoreRejectsFile() throws Exception {
        String patientId = register();
        UUID pid = UUID.fromString(patientId);

        mvc.perform(put("/api/v1/healthcare-consumers/patients/{id}/photo", patientId)
                        .with(user("healthcare.consumer.read"))
                        .contentType(MediaType.APPLICATION_JSON).content(photo(UUID.randomUUID())))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/healthcare-consumers/patients/{id}/photo", patientId)
                        .with(user("healthcare.consumer.read", "healthcare.consumer.create")))
                .andExpect(status().isForbidden());

        // The file store refuses a file uploaded for someone else: the patient keeps no photo.
        UUID foreign = UUID.randomUUID();
        when(fileRefs.attach(any(), eq(foreign), eq("PATIENT_PHOTO"), eq(pid)))
                .thenThrow(new BusinessRuleException("FILE_WRONG_RECORD", "This file was uploaded for a different record."));
        mvc.perform(put("/api/v1/healthcare-consumers/patients/{id}/photo", patientId).with(staff())
                        .contentType(MediaType.APPLICATION_JSON).content(photo(foreign)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("FILE_WRONG_RECORD"));

        // Another hospital cannot touch this patient's photo.
        mvc.perform(put("/api/v1/healthcare-consumers/patients/{id}/photo", patientId)
                        .with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                                        .claim("organizationId", TENANT.toString())
                                        .claim("hospitalId", UUID.randomUUID().toString())
                                        .claim("roles", List.of("RECEPTIONIST")))
                                .authorities(new SimpleGrantedAuthority("healthcare.consumer.update")))
                        .contentType(MediaType.APPLICATION_JSON).content(photo(UUID.randomUUID())))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isIn(403, 404));
    }
}
