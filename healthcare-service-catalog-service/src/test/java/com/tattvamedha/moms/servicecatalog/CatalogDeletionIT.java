package com.tattvamedha.moms.servicecatalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.reference.ReferenceChecker;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Deleting catalogue services and categories: local price/package/category dependencies are checked in PostgreSQL,
 * the seven services that store catalogue IDs are asked through the (mocked) {@link ReferenceChecker}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class CatalogDeletionIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.platform.deletion.quiet-period-seconds", () -> "0");
    }

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceChecker references;

    static final JwtRequestPostProcessor MANAGER = jwt().jwt(j -> j.subject(UUID.randomUUID().toString())
                    .claim("organizationId", TENANT.toString()).claim("hospitalId", HOSPITAL.toString())
                    .claim("username", "catalogue-admin").claim("roles", List.of("STAFF")))
            .authorities(new SimpleGrantedAuthority("healthcare.service.manage"), new SimpleGrantedAuthority("healthcare.service.read"));

    private String create(String path, String body) throws Exception {
        String json = mvc.perform(post(path).with(MANAGER).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.data.id");
    }

    private void deactivate(String path, String id) throws Exception {
        mvc.perform(patch(path + "/" + id + "/status").with(MANAGER).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"INACTIVE\",\"reason\":\"Created by mistake\"}")).andExpect(status().isOk());
    }

    private long rows(String table, String id) {
        return jdbc.queryForObject("select count(*) from " + table + " where id = ?::uuid", Long.class, id);
    }

    private static String code(String p) {
        return p + System.nanoTime() % 1_000_000;
    }

    @Test
    void servicesAndCategoriesFollowLocalAndCrossServiceRules() throws Exception {
        String category = create("/api/v1/healthcare-services/categories", "{\"code\":\"%s\",\"name\":\"Consultations\"}".formatted(code("CAT")));
        String service = create("/api/v1/healthcare-services/services", """
                {"code":"%s","name":"General consultation","categoryId":"%s","serviceType":"CONSULTATION","basePrice":500,"taxPercent":0}"""
                .formatted(code("SVC"), category));
        String price = create("/api/v1/healthcare-services/prices", """
                {"serviceId":"%s","tariffClass":"GENERAL","price":500,"effectiveFrom":"2026-01-01"}""".formatted(service));

        // Category still contains a service.
        deactivate("/api/v1/healthcare-services/categories", category);
        mvc.perform(delete("/api/v1/healthcare-services/categories/" + category).with(MANAGER))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SERVICE_CATEGORY_HAS_SERVICES"));

        // Service still has a price list entry.
        deactivate("/api/v1/healthcare-services/services", service);
        when(references.count(any(), any(), any(), any())).thenReturn(0L);
        mvc.perform(delete("/api/v1/healthcare-services/services/" + service).with(MANAGER))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HEALTHCARE_SERVICE_HAS_PRICES"));
        jdbc.update("delete from price_list_entries where id = ?::uuid", price);

        // Laboratory still orders it: blocked with the reason.
        reset(references);
        when(references.count(argThat(r -> r != null && r.service().equals("laboratory-service")), any(), any(), any())).thenReturn(4L);
        mvc.perform(delete("/api/v1/healthcare-services/services/" + service).with(MANAGER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This healthcare service cannot be deleted because it is used in laboratory tests or orders. Keep it deactivated instead."));

        // Nothing uses it any more: service, then the now-empty category, are removed.
        reset(references);
        when(references.count(any(), any(), any(), any())).thenReturn(0L);
        mvc.perform(delete("/api/v1/healthcare-services/services/" + service).with(MANAGER))
                .andExpect(status().isOk()).andExpect(jsonPath("$.message").value("Healthcare service deleted successfully."));
        mvc.perform(delete("/api/v1/healthcare-services/categories/" + category).with(MANAGER))
                .andExpect(status().isOk()).andExpect(jsonPath("$.message").value("Service category deleted successfully."));
        assertThat(rows("healthcare_services", service) + rows("service_categories", category)).isZero();
    }
}
