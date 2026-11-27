package com.tattvamedha.moms.medicine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.tattvamedha.moms.common.exception.ExternalServiceException;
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
 * Permanent deletion of a medicine master against real PostgreSQL. Other services' answers are simulated by
 * mocking the {@link ReferenceChecker}; the common /internal/references endpoint itself is tested in pharmacy-service.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "MOMS_IT_DB_URL", matches = ".+")
class MedicineDeletionIT {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("MOMS_IT_DB_URL"));
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.platform.outbox.relay-enabled", () -> "false");
        r.add("moms.platform.deletion.quiet-period-seconds", () -> "0");
        r.add("moms.platform.deletion.reconcile-initial-delay", () -> "PT1H");
    }

    static final UUID TENANT = UUID.randomUUID();

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean ReferenceChecker references;
    @Autowired com.tattvamedha.moms.common.persistence.DeletionReconciler reconciler;

    static JwtRequestPostProcessor user(String... authorities) {
        return jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", TENANT.toString())
                        .claim("username", "pharmacist").claim("roles", List.of("STAFF")))
                .authorities(java.util.Arrays.stream(authorities)
                        .map(a -> (org.springframework.security.core.GrantedAuthority) new SimpleGrantedAuthority(a)).toList());
    }

    static final JwtRequestPostProcessor MANAGER = user("medicine.manage", "medicine.read");

    private String create(String code) throws Exception {
        String body = """
                {"medicineCode":"%s","name":"Paracetamol %s","genericName":"Paracetamol","strength":"500 mg",
                 "dosageForm":"TABLET","unitOfIssue":"STRIP","scheduleCategory":"OTC","gstPercent":12}""".formatted(code, code);
        String json = mvc.perform(post("/api/v1/medicines/medicines").with(MANAGER).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.data.id");
    }

    private void deactivate(String id) throws Exception {
        mvc.perform(patch("/api/v1/medicines/medicines/" + id + "/status").with(MANAGER).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"INACTIVE\",\"reason\":\"Created by mistake\"}")).andExpect(status().isOk());
    }

    private long rows(String table, String column, String id) {
        return jdbc.queryForObject("select count(*) from " + table + " where " + column + " = ?::uuid", Long.class, id);
    }

    @Test
    void unusedInactiveMedicineIsPhysicallyDeletedWithItsIngredientsAndAnAuditEvent() throws Exception {
        String id = create("PCM" + System.nanoTime() % 100000);
        mvc.perform(post("/api/v1/medicines/ingredients").with(MANAGER).contentType(MediaType.APPLICATION_JSON)
                .content("{\"medicineId\":\"%s\",\"ingredientName\":\"Paracetamol\",\"amount\":\"500 mg\"}".formatted(id)))
                .andExpect(status().isCreated());

        // Active: must be deactivated first.
        mvc.perform(delete("/api/v1/medicines/medicines/" + id).with(MANAGER))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("DEACTIVATE_BEFORE_DELETE"))
                .andExpect(jsonPath("$.message").value("Deactivate this medicine before deleting it permanently."));
        deactivate(id);

        // Pharmacy still holds stock for it: blocked, nothing removed.
        when(references.count(argThat(r -> r != null && r.service().equals("pharmacy-service")), eq(UUID.fromString(id)), any(), any())).thenReturn(3L);
        mvc.perform(delete("/api/v1/medicines/medicines/" + id).with(MANAGER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEDICINE_IN_USE"))
                .andExpect(jsonPath("$.message").value("This medicine cannot be deleted because it is used in pharmacy stock or prescriptions. Keep it deactivated instead."));
        assertThat(rows("medicines", "id", id)).isEqualTo(1);

        // A service cannot answer: fail closed with 503, nothing removed.
        reset(references);
        when(references.count(any(), any(), any(), any())).thenThrow(new ExternalServiceException(
                "Treatment service could not confirm that this record is unused, so it was not deleted. Please try again shortly."));
        mvc.perform(delete("/api/v1/medicines/medicines/" + id).with(MANAGER))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Treatment service could not confirm that this record is unused, so it was not deleted. Please try again shortly."));
        assertThat(rows("medicines", "id", id)).isEqualTo(1);

        // Read-only users cannot delete.
        mvc.perform(delete("/api/v1/medicines/medicines/" + id).with(user("medicine.read"))).andExpect(status().isForbidden());

        // Unused everywhere: removed, ingredients removed, audit event queued.
        reset(references);
        when(references.count(any(), any(), any(), any())).thenReturn(0L);
        mvc.perform(delete("/api/v1/medicines/medicines/" + id).with(MANAGER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Medicine deleted successfully."));
        assertThat(rows("medicines", "id", id)).isZero();
        assertThat(rows("medicine_ingredients", "medicine_id", id)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from outbox_events where aggregate_id = ?::uuid and payload::text like '%MEDICINE_DELETED%'",
                Long.class, id)).isEqualTo(1);

        // Second attempt: a clear 404.
        mvc.perform(delete("/api/v1/medicines/medicines/" + id).with(MANAGER)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/medicines/medicines/" + id).with(MANAGER)).andExpect(status().isNotFound());
    }

    @Test
    void anotherTenantCannotDeleteTheMedicine() throws Exception {
        String id = create("ISO" + System.nanoTime() % 100000);
        deactivate(id);
        when(references.count(any(), any(), any(), any())).thenReturn(0L);
        var outsider = jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("organizationId", UUID.randomUUID().toString())
                        .claim("username", "other").claim("roles", List.of("STAFF")))
                .authorities(new SimpleGrantedAuthority("medicine.manage"));
        mvc.perform(delete("/api/v1/medicines/medicines/" + id).with(outsider)).andExpect(status().isNotFound());
        assertThat(rows("medicines", "id", id)).isEqualTo(1);
    }

    @Test
    void deletionLeavesATombstoneAndTheReconcilerReportsALateReference() throws Exception {
        String id = create("TMB" + System.nanoTime() % 100000);
        deactivate(id);
        when(references.count(any(), any(), any(), any())).thenReturn(0L);
        mvc.perform(delete("/api/v1/medicines/medicines/" + id).with(MANAGER)).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("select holders from deletion_tombstones where entity_type = 'medicine' and entity_id = ?::uuid",
                String.class, id)).contains("pharmacy-service|medicine|").contains("treatment-service|medicine|");

        // First check, nothing found: the next check is scheduled further out, the tombstone stays open.
        java.time.Instant later = java.time.Instant.now().plus(java.time.Duration.ofMinutes(3));
        assertThat(reconciler.reconcile(later)).isZero();
        assertThat(jdbc.queryForObject("select checks_done from deletion_tombstones where entity_id = ?::uuid", Integer.class, id)).isEqualTo(1);
        assertThat(reconciler.reconcile(later)).isZero(); // not due again yet

        // A delayed consumer in pharmacy wrote a reference after the delete: reported, tombstone closed.
        when(references.count(argThat(r -> r != null && r.service().equals("pharmacy-service")), eq(UUID.fromString(id)), any(), any())).thenReturn(2L);
        assertThat(reconciler.reconcile(later.plus(java.time.Duration.ofMinutes(11)))).isEqualTo(1);
        assertThat(jdbc.queryForObject("select late_references from deletion_tombstones where entity_id = ?::uuid", String.class, id))
                .isEqualTo("pharmacy-service:2");
        assertThat(jdbc.queryForObject("select reconciled_at is not null from deletion_tombstones where entity_id = ?::uuid", Boolean.class, id))
                .isTrue();
    }
}
