package com.tattvamedha.moms.department.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.tattvamedha.moms.department.exception.ServiceUnavailableException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Permanent department deletion and paged history against real PostgreSQL; other services are mocked. */
@EnabledIfEnvironmentVariable(named = "DEPARTMENT_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DepartmentDeletionIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("DEPARTMENT_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.department.deletion.quiet-period-seconds", () -> "0");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Value("${moms.security.jwt-secret}") String secret;
    @MockitoBean DepartmentReferenceClient references;

    UUID tenant;
    UUID hospital;
    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void scope() {
        tenant = UUID.randomUUID();
        hospital = UUID.randomUUID();
    }

    private UUID department(String status, UUID parent) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into departments(id,tenant_id,hospital_id,parent_department_id,department_code,department_name,department_type,status,created_at,updated_at)
                values (?,?,?,?,?,?,'CLINICAL',?,now(),now())""", id, tenant, hospital, parent, "D" + System.nanoTime() % 1_000_000, "Cardiology", status);
        return id;
    }

    @Test
    void onlyUnusedInactiveDepartmentsAreDeletedAndTheirHistoryIsKept() throws Exception {
        String admin = token(List.of("department.manage", "department.create", "department.update", "department.status.update", "department.delete", "department.head.assign", "department.read"));
        UUID active = department("ACTIVE", null);
        assertThat(call("DELETE", "/api/v1/departments/" + active, admin).body()).contains("DEACTIVATE_BEFORE_DELETE");

        UUID parent = department("INACTIVE", null);
        department("DRAFT", parent);
        HttpResponse<String> sub = call("DELETE", "/api/v1/departments/" + parent, admin);
        assertThat(sub.statusCode()).isEqualTo(409);
        assertThat(sub.body()).contains("DEPARTMENT_HAS_SUB_DEPARTMENTS");

        UUID draft = department("DRAFT", null);
        jdbc.update("insert into department_status_history(id,department_id,from_status,to_status,reason,changed_by,created_at,updated_at) values (?,?,null,'DRAFT','Created',?,now(),now())",
                UUID.randomUUID(), draft, UUID.randomUUID());

        // Administration still assigns staff to it.
        when(references.references(eq("administration-service"), eq(draft), any(), any())).thenReturn(2L);
        HttpResponse<String> used = call("DELETE", "/api/v1/departments/" + draft, admin);
        assertThat(used.statusCode()).isEqualTo(409);
        assertThat(used.body()).contains("DEPARTMENT_IN_USE").contains("staff assignments or shifts").contains("correlationId");

        // Hospital service down: fail closed.
        reset(references);
        when(references.references(any(), any(), any(), any())).thenThrow(new ServiceUnavailableException(
                "Hospital service could not confirm that this department is unused, so it was not deleted. Please try again shortly."));
        HttpResponse<String> down = call("DELETE", "/api/v1/departments/" + draft, admin);
        assertThat(down.statusCode()).isEqualTo(503);
        assertThat(down.body()).contains("DEPENDENCY_UNAVAILABLE");

        // Another hospital's administrator cannot delete it.
        reset(references);
        when(references.references(any(), any(), any(), any())).thenReturn(0L);
        String outsider = token(List.of("department.manage", "department.create", "department.update", "department.status.update", "department.delete", "department.head.assign"), tenant, UUID.randomUUID());
        assertThat(call("DELETE", "/api/v1/departments/" + draft, outsider).statusCode()).isEqualTo(403);

        assertThat(call("DELETE", "/api/v1/departments/" + draft, admin).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from departments where id = ?", Long.class, draft)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from department_status_history where department_id = ?", Long.class, draft)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from department_audit_logs where department_id = ? and action = 'DEPARTMENT_DELETED'",
                Long.class, draft)).isEqualTo(1);
        assertThat(call("DELETE", "/api/v1/departments/" + draft, admin).statusCode()).isEqualTo(404);
    }

    @Test
    void statusHistoryIsPagedNewestFirst() throws Exception {
        UUID id = department("ACTIVE", null);
        for (int i = 0; i < 25; i++) {
            jdbc.update("insert into department_status_history(id,department_id,from_status,to_status,reason,changed_by,created_at,updated_at) values (?,?, 'ACTIVE','INACTIVE',?,?,now() - (? * interval '1 minute'),now())",
                    UUID.randomUUID(), id, "change " + i, UUID.randomUUID(), i);
        }
        String reader = token(List.of("department.read"));
        String page = call("GET", "/api/v1/departments/" + id + "/status-history?size=10", reader).body();
        assertThat(page).contains("\"totalElements\":25").contains("\"totalPages\":3").contains("\"hasNext\":true");
        assertThat(page.indexOf("change 0")).isLessThan(page.indexOf("change 9"));
        String last = call("GET", "/api/v1/departments/" + id + "/status-history?size=10&page=2", reader).body();
        assertThat(last).contains("\"last\":true").contains("change 24");
        // Oversized pages are clamped, never unbounded.
        assertThat(call("GET", "/api/v1/departments/" + id + "/status-history?size=5000", reader).body()).contains("\"size\":100");
    }

    @Test
    void departmentDirectoryListsOnlyActiveDepartmentsOfTheHospitalByName() throws Exception {
        UUID active = department("ACTIVE", null);
        department("INACTIVE", null);
        department("DRAFT", null);
        UUID deleted = department("ACTIVE", null);
        jdbc.update("update departments set deleted = true where id = ?", deleted);
        jdbc.update("update departments set department_name = 'Accident and Emergency' where id = ?", active);

        String patient = token(List.of("patient.self.read"));
        HttpResponse<String> r = call("GET", "/api/v1/departments/directory?hospitalId=" + hospital, patient);
        assertThat(r.statusCode()).isEqualTo(200);
        JsonNode list = json.readTree(r.body());
        assertThat(list).hasSize(1);
        assertThat(list.get(0).path("departmentId").asText()).isEqualTo(active.toString());
        assertThat(list.get(0).path("name").asText()).isEqualTo("Accident and Emergency");

        // Another hospital's departments never appear.
        assertThat(json.readTree(call("GET", "/api/v1/departments/directory?hospitalId=" + UUID.randomUUID(), patient).body())).isEmpty();
        // A token without patient or department read permission is refused.
        assertThat(call("GET", "/api/v1/departments/directory?hospitalId=" + hospital, token(List.of("billing.read"))).statusCode())
                .isEqualTo(403);
    }

    private HttpResponse<String> call(String method, String path, String bearer) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).method(method, HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private String token(List<String> authorities) throws Exception {
        return token(authorities, tenant, hospital);
    }

    private String token(List<String> authorities, UUID tenantId, UUID hospitalId) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString())
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .audience(List.of("department-service")).claim("organizationId", tenantId.toString())
                .claim("hospitalId", hospitalId.toString()).claim("authorities", authorities).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
