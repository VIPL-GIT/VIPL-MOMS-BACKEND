package com.tattvamedha.moms.tenant.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Organisation directory for the MOMS Patient app: ACTIVE, not deleted organisations only, public fields, search by
 * name or city, paging, and the permission check. Requires TENANT_IT_DB_URL (a database this test may migrate).
 */
@EnabledIfEnvironmentVariable(named = "TENANT_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TenantDirectoryIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("TENANT_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Value("${moms.security.jwt-secret}") String secret;
    @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer;
    @Value("${moms.security.jwt-audience:tenant-service}") String audience;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();
    UUID tenant = UUID.randomUUID();
    UUID hospital = UUID.randomUUID();
    final String marker = "Zq" + Long.toString(System.nanoTime(), 36);

    private UUID organisation(String name, String status, boolean deleted, String city) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into tenants(id,tenant_code,tenant_name,legal_name,tax_number,timezone,currency,status,deleted,created_at,updated_at)
                values (?,?,?,?, 'SECRET-PAN','Asia/Kolkata','INR',?,?,now(),now())""",
                id, "T" + id.toString().substring(0, 12), name, name + " Pvt Ltd", status, deleted);
        if (city != null) {
            jdbc.update("""
                    insert into tenant_addresses(id,tenant_id,address_type,address_line1,city,state,country,postal_code,primary_address,active,created_at,updated_at)
                    values (?,?,'REGISTERED','1 Main Road',?,'Andhra Pradesh','India','516001',true,true,now(),now())""",
                    UUID.randomUUID(), id, city);
        }
        return id;
    }

    @Test
    void patientsFindOnlyActiveOrganisationsWithPublicFields() throws Exception {
        UUID active = organisation(marker + " Health", "ACTIVE", false, "Kadapa");
        organisation(marker + " Draft Group", "DRAFT", false, "Kadapa");
        organisation(marker + " Suspended", "SUSPENDED", false, null);
        organisation(marker + " Deleted", "ACTIVE", true, null);
        for (int i = 0; i < 22; i++) organisation(marker + " Branch " + String.format("%02d", i), "ACTIVE", false, null);
        String patient = token(null, List.of("patient.self.link"));

        JsonNode found = get("/api/v1/tenants/directory?search=" + marker + "%20Health", patient, 200);
        assertThat(found.path("content")).hasSize(1);
        JsonNode o = found.path("content").get(0);
        assertThat(o.path("tenantId").asText()).isEqualTo(active.toString());
        assertThat(o.path("city").asText()).isEqualTo("Kadapa");
        assertThat(found.toString()).doesNotContain("SECRET-PAN").doesNotContain("Pvt Ltd");

        JsonNode page0 = get("/api/v1/tenants/directory?search=" + marker + "&size=20", patient, 200);
        assertThat(page0.path("content")).hasSize(20);
        assertThat(page0.path("hasNext").asBoolean()).isTrue();
        JsonNode page1 = get("/api/v1/tenants/directory?search=" + marker + "&size=20&page=1", patient, 200);
        assertThat(page1.path("content")).hasSize(3); // 23 active; draft, suspended and deleted are never listed
        assertThat(page1.path("hasNext").asBoolean()).isFalse();

        assertThat(call("GET", "/api/v1/tenants/directory", null, token(null, List.of("billing.read"))).statusCode()).isEqualTo(403);
    }

    @Test
    void organisationNamesForOtherServicesOnly() throws Exception {
        UUID a = organisation(marker + " Names A", "ACTIVE", false, null);
        UUID b = organisation(marker + " Names B", "SUSPENDED", false, null);
        JsonNode names = get("/api/v1/internal/tenants/names?ids=" + a + "," + b + "," + UUID.randomUUID(),
                token(null, List.of("internal.service")), 200).path("names");
        assertThat(names.path(a.toString()).asText()).isEqualTo(marker + " Names A");
        assertThat(names.path(b.toString()).asText()).isEqualTo(marker + " Names B");
        assertThat(names.size()).isEqualTo(2);
        assertThat(call("GET", "/api/v1/internal/tenants/names?ids=" + a, null, token(null, List.of("patient.self.link"))).statusCode())
                .isEqualTo(403);
    }

    private JsonNode get(String path, String bearer, int expected) throws Exception {
        HttpResponse<String> r = call("GET", path, null, bearer);
        assertThat(r.statusCode()).as(path + " -> " + r.body()).isEqualTo(expected);
        return json.readTree(r.body());
    }

    private HttpResponse<String> call(String method, String path, String body, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json");
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String token(UUID staffId, List<String> authorities) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .subject(UUID.randomUUID().toString())
                .issuer(issuer)
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .claim("organizationId", tenant.toString())
                .claim("hospitalId", hospital.toString())
                .audience(List.of(audience))
                .claim("authorities", authorities);
        if (staffId != null) claims.claim("staffId", staffId.toString());
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
