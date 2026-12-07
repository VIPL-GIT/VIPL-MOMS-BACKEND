package com.tattvamedha.moms.department.integration;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.tattvamedha.moms.common.files.FileReferenceClient;

/** Public listing of departments: opt-in, hospital-scoped, administrative units refused, audited, internal list for services only. */
@EnabledIfEnvironmentVariable(named = "DEPARTMENT_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DepartmentPublicListingIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("DEPARTMENT_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Value("${moms.security.jwt-secret}") String secret;
    @MockitoBean DepartmentReferenceClient references;
    @MockitoBean FileReferenceClient files;
    private final JsonMapper json = JsonMapper.builder().build();

    private UUID department(UUID tenant, UUID hospital, String name, String type) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into departments(id,tenant_id,hospital_id,department_code,department_name,department_type,status,description,created_at,updated_at)
                values (?,?,?,?,?,?,'ACTIVE','Internal note: cost centre 42',now(),now())""", id, tenant, hospital, "D" + System.nanoTime() % 1_000_000, name, type);
        return id;
    }

    @Test
    void optInListingPerHospital() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID hospital = UUID.randomUUID();
        UUID cardio = department(tenant, hospital, "Cardiology", "CLINICAL");
        UUID accounts = department(tenant, hospital, "Accounts", "ADMINISTRATIVE");
        jdbc.update("insert into department_specialties(id,department_id,specialty_code,specialty_name,active,created_at,updated_at) values (?,?,'IC','Interventional Cardiology',true,now(),now())",
                UUID.randomUUID(), cardio);
        String admin = token(List.of("department.read", "department.update"), tenant, hospital);
        String service = serviceToken();

        // Not public by default.
        JsonNode list = json.readTree(send("GET", "/api/v1/departments/public-listing?hospitalId=" + hospital, null, admin, 200));
        assertThat(list.size()).isEqualTo(2);
        assertThat(list.valueStream().noneMatch(n -> n.path("listed").asBoolean())).isTrue();
        assertThat(json.readTree(send("GET", "/internal/discovery/departments?hospitalIds=" + hospital, null, service, 200)).size()).isZero();

        // List Cardiology with patient-facing text.
        send("PUT", "/api/v1/departments/public-listing?hospitalId=" + hospital,
                "[{\"departmentId\":\"" + cardio + "\",\"listed\":true,\"publicDescription\":\"Heart care\"}]", admin, 200);
        JsonNode published = json.readTree(send("GET", "/internal/discovery/departments?hospitalIds=" + hospital, null, service, 200));
        assertThat(published.size()).isEqualTo(1);
        assertThat(published.get(0).path("name").asText()).isEqualTo("Cardiology");
        assertThat(published.get(0).path("description").asText()).isEqualTo("Heart care");
        assertThat(published.get(0).path("specialties").get(0).asText()).isEqualTo("Interventional Cardiology");
        assertThat(published.toString()).doesNotContain("cost centre");

        // Administrative departments cannot be published.
        send("PUT", "/api/v1/departments/public-listing?hospitalId=" + hospital, "[{\"departmentId\":\"" + accounts + "\",\"listed\":true}]", admin, 400);
        // Another hospital's department cannot be changed through this hospital.
        UUID otherHospital = UUID.randomUUID();
        UUID foreign = department(tenant, otherHospital, "Neurology", "CLINICAL");
        send("PUT", "/api/v1/departments/public-listing?hospitalId=" + hospital, "[{\"departmentId\":\"" + foreign + "\",\"listed\":true}]", admin, 400);
        // Without update authority, or for another hospital: refused.
        send("PUT", "/api/v1/departments/public-listing?hospitalId=" + hospital, "[]", token(List.of("department.read"), tenant, hospital), 403);
        send("PUT", "/api/v1/departments/public-listing?hospitalId=" + otherHospital, "[]", token(List.of("department.update"), tenant, hospital), 403);
        // Users cannot read the internal list.
        send("GET", "/internal/discovery/departments?hospitalIds=" + hospital, null, admin, 403);

        // An inactive department disappears from the public list.
        jdbc.update("update departments set status='INACTIVE' where id=?", cardio);
        assertThat(json.readTree(send("GET", "/internal/discovery/departments?hospitalIds=" + hospital, null, service, 200)).size()).isZero();

        assertThat(jdbc.queryForObject("select count(*) from department_audit_logs where department_id=? and action='PUBLIC_LISTING_ON'", Integer.class, cardio)).isEqualTo(1);
    }

    private String send(String method, String path, String body, String bearer, int expected) throws Exception {
        HttpResponse<String> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(method + " " + path + " -> " + r.body()).isEqualTo(expected);
        return r.body();
    }

    private String serviceToken() throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().subject("healthcare-consumer-service")
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .audience(List.of("department-service")).claim("tokenType", "SERVICE").claim("authorities", List.of("internal.service")).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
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
