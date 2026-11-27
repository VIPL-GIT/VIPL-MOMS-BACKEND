package com.tattvamedha.moms.hospital.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.tattvamedha.moms.hospital.exception.ServiceUnavailableException;
import com.tattvamedha.moms.hospital.integration.reference.FacilityReferenceClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hospital discovery for the MOMS Patient app: ACTIVE hospitals of one organisation only, public fields, search by
 * name or city, paging, and the permission check. Requires HOSPITAL_IT_DB_URL.
 */
@EnabledIfEnvironmentVariable(named = "HOSPITAL_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HospitalDirectoryIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("HOSPITAL_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.services.tenant.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Value("${moms.security.jwt-secret}") String secret;
    @Value("${moms.security.jwt-issuer}") String issuer;
    @Value("${moms.security.jwt-audience}") String audience;

    @MockitoBean FacilityReferenceClient references;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    private UUID hospital(UUID tenant, String name, String status, String city) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into hospitals(id,tenant_id,hospital_code,hospital_name,hospital_type,timezone,status,deleted,created_at,updated_at,version,tax_number)
                values (?,?,?,?,'GENERAL','Asia/Kolkata',?,false,now(),now(),0,'SECRET-TAX')""",
                id, tenant, "D-" + id.toString().substring(0, 8), name, status);
        if (city != null) {
            jdbc.update("""
                    insert into hospital_addresses(id,hospital_id,address_line1,city,state,country,postal_code,primary_address,active,created_at,updated_at,version)
                    values (?,?,'1 Main Road',?,'Andhra Pradesh','India','516001',true,true,now(),now(),0)""",
                    UUID.randomUUID(), id, city);
        }
        return id;
    }

    @Test
    void patientsSeeOnlyActiveHospitalsOfTheOrganisationWithPublicFields() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID active = hospital(tenant, "Kadapa General", "ACTIVE", "Kadapa");
        hospital(tenant, "Kadapa Annexe (draft)", "DRAFT", "Kadapa");
        hospital(tenant, "Old Wing (closed)", "CLOSED", null);
        for (int i = 0; i < 24; i++) hospital(tenant, "Branch " + String.format("%02d", i), "ACTIVE", "Tirupati");
        hospital(other, "Other Org Hospital", "ACTIVE", "Kadapa");
        String patient = token(UUID.randomUUID(), List.of("patient.self.read"));

        JsonNode page0 = get("/api/v1/hospitals/directory?tenantId=" + tenant + "&size=20", patient, 200);
        assertThat(page0.path("content")).hasSize(20);
        assertThat(page0.path("hasNext").asBoolean()).isTrue();
        JsonNode page1 = get("/api/v1/hospitals/directory?tenantId=" + tenant + "&size=20&page=1", patient, 200);
        assertThat(page1.path("content")).hasSize(5); // 25 ACTIVE in total; draft and closed are never listed
        assertThat(page1.path("hasNext").asBoolean()).isFalse();

        JsonNode byCity = get("/api/v1/hospitals/directory?tenantId=" + tenant + "&search=kadapa", patient, 200);
        assertThat(byCity.path("content")).hasSize(1);
        JsonNode h = byCity.path("content").get(0);
        assertThat(h.path("hospitalId").asText()).isEqualTo(active.toString());
        assertThat(h.path("city").asText()).isEqualTo("Kadapa");
        assertThat(h.has("taxNumber")).isFalse(); // internal fields are never exposed
        assertThat(byCity.toString()).doesNotContain("SECRET-TAX");

        // A wildcard in the search text is literal, not a pattern.
        assertThat(get("/api/v1/hospitals/directory?tenantId=" + tenant + "&search=%25", patient, 200).path("content")).isEmpty();
        // Without a self-service or hospital permission the directory is refused.
        call("GET", "/api/v1/hospitals/directory?tenantId=" + tenant, null, token(UUID.randomUUID(), List.of("billing.read")));
        assertThat(call("GET", "/api/v1/hospitals/directory?tenantId=" + tenant, null, token(UUID.randomUUID(), List.of("billing.read")))
                .statusCode()).isEqualTo(403);
    }

    /** Staff without hospital.read can name the hospitals they work in (header and switcher), never another organisation's. */
    @Test
    void signedInStaffGetNamesOfTheirOrganisationsHospitalsOnly() throws Exception {
        UUID tenant = UUID.randomUUID();
        UUID a = hospital(tenant, "Medispring Test", "ACTIVE", null);
        UUID b = hospital(tenant, "Anvitha Test", "ACTIVE", null);
        UUID foreign = hospital(UUID.randomUUID(), "Other Org Hospital", "ACTIVE", null);
        String doctor = token(tenant, List.of("appointment.consult"));

        JsonNode names = get("/api/v1/hospitals/names?ids=" + a + "&ids=" + b + "&ids=" + foreign + "&ids=" + UUID.randomUUID(), doctor, 200);
        assertThat(names).hasSize(2);
        assertThat(names.get(0).path("hospitalName").asText()).isEqualTo("Anvitha Test");   // sorted by name
        assertThat(names.get(1).path("id").asText()).isEqualTo(a.toString());
        assertThat(names.toString()).doesNotContain("SECRET-TAX").doesNotContain("Other Org Hospital");
        assertThat(names.get(0).has("taxNumber")).isFalse();
        // Too many ids at once is refused politely.
        StringBuilder many = new StringBuilder("/api/v1/hospitals/names?ids=" + a);
        for (int i = 0; i < 30; i++) many.append("&ids=").append(UUID.randomUUID());
        assertThat(call("GET", many.toString(), null, doctor).statusCode()).isEqualTo(400);
    }

    private JsonNode get(String path, String bearer, int expected) throws Exception {
        return expect(call("GET", path, null, bearer), expected);
    }

    private JsonNode expect(HttpResponse<String> response, int expected) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(expected);
        return response.body() == null || response.body().isBlank() ? null : json.readTree(response.body());
    }

    private HttpResponse<String> call(String method, String path, String body, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer)
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String token(UUID tenant, List<String> authorities) throws Exception {
        UUID hospital = UUID.randomUUID();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject(UUID.randomUUID().toString())
                .issuer(issuer)
                .audience(List.of(audience))
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .claim("organizationId", tenant.toString())
                .claim("hospitalId", hospital.toString())
                .claim("authorities", authorities)
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
