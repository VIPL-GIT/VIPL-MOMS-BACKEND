package com.tattvamedha.moms.medicine;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.files.FileReferenceClient;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Medicine pictures in the central file store (mocked): set, replace (old retired), remove, tenant isolation, permission. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class MedicineImageIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @MockitoBean FileReferenceClient fileRefs;

    static JwtRequestPostProcessor user(UUID tenant, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", tenant.toString())
                        .claim("username", "tst-pha-01").claim("roles", List.of("STAFF")))
                .authorities(java.util.Arrays.stream(authorities)
                        .map(a -> (org.springframework.security.core.GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static final JwtRequestPostProcessor MANAGER = user(TENANT, "medicine.manage", "medicine.read");

    private String create() throws Exception {
        String code = "IMG" + System.nanoTime() % 1_000_000;
        String body = """
                {"medicineCode":"%s","name":"Amoxicillin %s","genericName":"Amoxicillin","strength":"500 mg",
                 "dosageForm":"CAPSULE","unitOfIssue":"STRIP","scheduleCategory":"OTC","gstPercent":12}""".formatted(code, code);
        String json = mvc.perform(post("/api/v1/medicines/medicines").with(MANAGER).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.data.id");
    }

    private static String image(UUID fileId) {
        return "{\"fileId\":\"" + fileId + "\"}";
    }

    @Test
    void setReplaceRemoveAndRefuse() throws Exception {
        String id = create();
        UUID mid = UUID.fromString(id);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        mvc.perform(put("/api/v1/medicines/medicines/{id}/image", id).with(MANAGER).contentType(MediaType.APPLICATION_JSON).content(image(first)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MEDICINE_IMAGE_UPDATED"))
                .andExpect(jsonPath("$.data.imageFileId").value(first.toString()));
        verify(fileRefs).attach(any(), eq(first), eq("MEDICINE_IMAGE"), eq(mid));

        mvc.perform(put("/api/v1/medicines/medicines/{id}/image", id).with(MANAGER).contentType(MediaType.APPLICATION_JSON).content(image(second)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.imageFileId").value(second.toString()));
        verify(fileRefs).retire(any(), eq(first), eq(mid));

        // Read-only users and other organisations cannot change it.
        UUID third = UUID.randomUUID();
        mvc.perform(put("/api/v1/medicines/medicines/{id}/image", id).with(user(TENANT, "medicine.read"))
                        .contentType(MediaType.APPLICATION_JSON).content(image(third)))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/medicines/medicines/{id}/image", id).with(user(UUID.randomUUID(), "medicine.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(image(third)))
                .andExpect(status().isNotFound());
        verify(fileRefs, never()).attach(any(), eq(third), any(), any());

        mvc.perform(delete("/api/v1/medicines/medicines/{id}/image", id).with(MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MEDICINE_IMAGE_REMOVED"))
                .andExpect(jsonPath("$.data.imageFileId").doesNotExist());
        verify(fileRefs).retire(any(), eq(second), eq(mid));
    }
}
