package com.tattvamedha.moms.inventory;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.test.web.servlet.MockMvc;

/** Phase 17: a picture of an inventory item in the central file store (mocked): set, replace, remove, refusals. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class InventoryItemImageIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("spring.datasource.username", () -> System.getenv().getOrDefault("MOMS_IT_DB_USER", "postgres"));
        r.add("spring.datasource.password", () -> System.getenv().getOrDefault("MOMS_IT_DB_PASSWORD", "postgres"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL_A = UUID.randomUUID();
    static final UUID HOSPITAL_B = UUID.randomUUID();

    @Autowired
    MockMvc mvc;
    @org.springframework.test.context.bean.override.mockito.MockitoBean com.tattvamedha.moms.common.files.FileReferenceClient files;

    static JwtRequestPostProcessor user(UUID hospital, String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                        .claim("organizationId", TENANT.toString())
                        .claim("hospitalId", hospital.toString())
                        .claim("username", "it-user")
                        .claim("roles", List.of("STAFF")))
                .authorities(java.util.Arrays.stream(authorities).map(a -> (org.springframework.security.core.GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    @Test
    void itemPicturesFollowTheHospitalAndTheMasterPermission() throws Exception {
        String body = "{\"code\":\"IMG" + System.nanoTime() % 100000 + "\",\"name\":\"Infusion pump\",\"category\":\"CONSUMABLE\",\"unitOfMeasure\":\"NOS\",\"reorderLevel\":2,\"gstPercent\":12}";
        String created = mvc.perform(post("/api/v1/inventory/items").with(user(HOSPITAL_A, "inventory.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(created, "$.data.id");
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        mvc.perform(put("/api/v1/inventory/items/{id}/image", id).with(user(HOSPITAL_A, "inventory.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + first + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.imageFileId").value(first.toString()));
        org.mockito.Mockito.verify(files).attach(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(first),
                org.mockito.ArgumentMatchers.eq("INVENTORY_IMAGE"), org.mockito.ArgumentMatchers.eq(UUID.fromString(id)));
        mvc.perform(put("/api/v1/inventory/items/{id}/image", id).with(user(HOSPITAL_A, "inventory.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + second + "\"}"))
                .andExpect(status().isOk());
        org.mockito.Mockito.verify(files).retire(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(first),
                org.mockito.ArgumentMatchers.eq(UUID.fromString(id)));
        // Editing the item's details keeps its picture.
        mvc.perform(put("/api/v1/inventory/items/{id}", id).with(user(HOSPITAL_A, "inventory.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content(body.replace("Infusion pump", "Infusion pump (volumetric)")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.imageFileId").value(second.toString()));

        mvc.perform(put("/api/v1/inventory/items/{id}/image", id).with(user(HOSPITAL_A, "inventory.read"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/inventory/items/{id}/image", id).with(user(HOSPITAL_B, "inventory.master.manage"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"fileId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/v1/inventory/items/{id}/image", id).with(user(HOSPITAL_A, "inventory.master.manage")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.imageFileId").doesNotExist());
        org.mockito.Mockito.verify(files).retire(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(second),
                org.mockito.ArgumentMatchers.eq(UUID.fromString(id)));
    }
}
