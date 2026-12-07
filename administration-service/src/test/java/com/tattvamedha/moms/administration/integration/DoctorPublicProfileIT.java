package com.tattvamedha.moms.administration.integration;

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

/** Doctor public profiles: opt-in, doctors only, private details never published, services-only internal list. */
@EnabledIfEnvironmentVariable(named = "ADMINISTRATION_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DoctorPublicProfileIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("ADMINISTRATION_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Value("${moms.security.jwt-secret}") String secret;
    @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer;
    final HttpClient http = HttpClient.newHttpClient();
    final JsonMapper json = JsonMapper.builder().build();
    final UUID tenant = UUID.randomUUID();
    final UUID hospital = UUID.randomUUID();

    private UUID staff(String type) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into staff(id,tenant_id,employee_code,first_name,last_name,display_name,staff_type,employment_type,joining_date,status,
                                  primary_hospital_id,mobile,work_email,created_at,updated_at)
                values (?,?,?,'Asha','Public','Dr Asha Public',?,'FULL_TIME',current_date - 30,'ACTIVE',?,'9888877777','asha.private@example.test',now(),now())""",
                id, tenant, "E" + id.toString().substring(0, 8), type, hospital);
        jdbc.update("""
                insert into staff_hospital_assignments(id,staff_id,tenant_id,hospital_id,hospital_name,start_date,active,created_at,updated_at)
                values (?,?,?,?,'Public Test Hospital',current_date - 30,true,now(),now())""", UUID.randomUUID(), id, tenant, hospital);
        return id;
    }

    @Test
    void publishDoctorProfile() throws Exception {
        UUID doctor = staff("DOCTOR");
        UUID nurse = staff("NURSE");
        jdbc.update("""
                insert into staff_professional_profiles(id,staff_id,profession_type,primary_specialty,registration_council,registration_number,verified,created_at,updated_at)
                values (?,?,'DOCTOR','Cardiology','Test Council','REG-SECRET-123',true,now(),now())""", UUID.randomUUID(), doctor);
        jdbc.update("""
                insert into staff_qualifications(id,staff_id,qualification_type,degree_name,institution_name,certificate_number,created_at,updated_at)
                values (?,?,'DEGREE','MBBS','Test College','CERT-SECRET-9',now(),now())""", UUID.randomUUID(), doctor);
        String admin = user(List.of("staff.read", "administration.staff.update"));
        String service = serviceToken();

        assertThat(json.readTree(call("GET", "/api/v1/administration/staff/" + doctor + "/public-profile", null, admin, 200)).path("listed").asBoolean()).isFalse();
        assertThat(json.readTree(call("GET", "/api/v1/administration/internal/discovery/doctors?hospitalIds=" + hospital, null, service, 200)).size()).isZero();

        call("PUT", "/api/v1/administration/staff/" + doctor + "/public-profile",
                "{\"listed\":true,\"bio\":\"Heart specialist\",\"languages\":[\"English\",\"Telugu\"],\"experienceYears\":12}", admin, 200);
        JsonNode list = json.readTree(call("GET", "/api/v1/administration/internal/discovery/doctors?hospitalIds=" + hospital, null, service, 200));
        assertThat(list.size()).isEqualTo(1);
        JsonNode d = list.get(0);
        assertThat(d.path("name").asText()).isEqualTo("Dr Asha Public");
        assertThat(d.path("specialty").asText()).isEqualTo("Cardiology");
        assertThat(d.path("qualifications").get(0).asText()).isEqualTo("MBBS");
        assertThat(d.path("languages").size()).isEqualTo(2);
        assertThat(d.path("registrationVerified").asBoolean()).isTrue();
        assertThat(d.path("hospitals").get(0).path("hospitalId").asText()).isEqualTo(hospital.toString());
        assertThat(d.toString()).doesNotContain("9888877777").doesNotContain("asha.private").doesNotContain("REG-SECRET").doesNotContain("CERT-SECRET");

        // Only doctors can be published; read-only staff cannot change profiles; users cannot read the internal list.
        call("PUT", "/api/v1/administration/staff/" + nurse + "/public-profile", "{\"listed\":true}", admin, 400);
        call("PUT", "/api/v1/administration/staff/" + doctor + "/public-profile", "{\"listed\":false}", user(List.of("staff.read")), 403);
        call("GET", "/api/v1/administration/internal/discovery/doctors?hospitalIds=" + hospital, null, admin, 403);

        // A doctor who leaves (status not ACTIVE) disappears.
        jdbc.update("update staff set status='INACTIVE' where id=?", doctor);
        assertThat(json.readTree(call("GET", "/api/v1/administration/internal/discovery/doctors?hospitalIds=" + hospital, null, service, 200)).size()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from staff_audit_logs where staff_id=? and action='PUBLIC_PROFILE_PUBLISHED'", Integer.class, doctor)).isEqualTo(1);
    }

    private String call(String method, String path, String body, String bearer, int expected) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json");
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).as(method + " " + path + " -> " + r.body()).isEqualTo(expected);
        return r.body();
    }

    private String serviceToken() throws Exception {
        return sign(new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE")
                .claim("authorities", List.of("internal.service")));
    }

    private String user(List<String> authorities) throws Exception {
        return sign(new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString())
                .claim("organizationId", tenant.toString()).claim("hospitalId", hospital.toString()).claim("authorities", authorities));
    }

    private String sign(JWTClaimsSet.Builder claims) throws Exception {
        claims.issuer(issuer).audience(java.util.List.of("moms-platform")).issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(600)));
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
