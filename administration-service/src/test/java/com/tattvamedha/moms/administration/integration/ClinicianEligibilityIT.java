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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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

/**
 * Which staff may be offered as a doctor for a hospital and department (used by appointment booking). Regression for
 * doctors being offered after they were suspended or moved, and for primary-department doctors being refused.
 * Requires ADMINISTRATION_IT_DB_URL.
 */
@EnabledIfEnvironmentVariable(named = "ADMINISTRATION_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ClinicianEligibilityIT {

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

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();

    final UUID tenant = UUID.randomUUID();
    final UUID hospital = UUID.randomUUID();
    final UUID otherHospital = UUID.randomUUID();
    final UUID cardiology = UUID.randomUUID();
    final UUID orthopedics = UUID.randomUUID();

    private UUID staff(UUID tenantId, String type, String status, UUID primaryHospital, UUID primaryDepartment) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into staff(id,tenant_id,employee_code,first_name,last_name,display_name,staff_type,employment_type,joining_date,status,
                                  primary_hospital_id,primary_department_id,created_at,updated_at)
                values (?,?,?,'Test','Doctor','Test Doctor',?,'FULL_TIME',current_date - 30,?,?,?,now(),now())""",
                id, tenantId, "E" + id.toString().substring(0, 8), type, status, primaryHospital, primaryDepartment);
        return id;
    }

    private void departmentAssignment(UUID staffId, UUID hospitalId, UUID departmentId, boolean active) {
        jdbc.update("""
                insert into staff_department_assignments(id,staff_id,hospital_id,hospital_name,department_id,department_name,start_date,active,created_at,updated_at)
                values (?,?,?,'Test Hospital',?,'Test Department',current_date - 10,?,now(),now())""",
                UUID.randomUUID(), staffId, hospitalId, departmentId, active);
    }

    @Test
    void onlyActiveDoctorsAssignedToTheHospitalAndDepartmentAreEligible() throws Exception {
        UUID primaryCardiology = staff(tenant, "DOCTOR", "ACTIVE", hospital, cardiology);       // primary department only
        UUID assignedCardiology = staff(tenant, "DOCTOR", "ACTIVE", hospital, null);
        departmentAssignment(assignedCardiology, hospital, cardiology, true);                  // assignment row only
        UUID orthopedicsDoctor = staff(tenant, "DOCTOR", "ACTIVE", hospital, orthopedics);
        UUID movedAway = staff(tenant, "DOCTOR", "ACTIVE", hospital, null);
        departmentAssignment(movedAway, hospital, cardiology, false);                          // ended assignment
        UUID suspended = staff(tenant, "DOCTOR", "SUSPENDED", hospital, cardiology);
        UUID nurse = staff(tenant, "NURSE", "ACTIVE", hospital, cardiology);
        UUID otherHospitalDoctor = staff(tenant, "DOCTOR", "ACTIVE", otherHospital, cardiology);
        UUID otherTenantDoctor = staff(UUID.randomUUID(), "DOCTOR", "ACTIVE", hospital, cardiology);
        List<UUID> all = List.of(primaryCardiology, assignedCardiology, orthopedicsDoctor, movedAway, suspended, nurse,
                otherHospitalDoctor, otherTenantDoctor, UUID.randomUUID());

        assertThat(eligible(cardiology, all)).containsExactlyInAnyOrder(primaryCardiology, assignedCardiology);
        assertThat(eligible(orthopedics, all)).containsExactly(orthopedicsDoctor);
        assertThat(eligible(null, all)).containsExactlyInAnyOrder(primaryCardiology, assignedCardiology, orthopedicsDoctor, movedAway);

        // The single-clinician lookup used when a schedule is created follows the same department rule.
        HttpResponse<String> one = call("GET", "/api/v1/administration/internal/clinicians/" + primaryCardiology
                + "?tenantId=" + tenant + "&hospitalId=" + hospital, null, serviceToken());
        assertThat(one.statusCode()).isEqualTo(200);
        assertThat(one.body()).contains(cardiology.toString());

        // Staff tokens may not call it.
        HttpResponse<String> staffCall = call("POST", "/api/v1/administration/internal/clinicians/eligible",
                body(cardiology, all), staffToken());
        assertThat(staffCall.statusCode()).isEqualTo(403);
    }

    /** Phase 23: the signature block of a signed summary prints what the professional profile records — nothing invented. */
    @Test
    void signatureBlockShowsTheRecordedRegistrationOnly() throws Exception {
        UUID withProfile = staff(tenant, "DOCTOR", "ACTIVE", hospital, cardiology);
        jdbc.update("""
                insert into staff_professional_profiles(id,staff_id,profession_type,primary_specialty,registration_council,registration_number,
                                                         verified,created_at,updated_at)
                values (?,?,'DOCTOR','TEST Cardiology','TEST Council','TEST-REG-9',true,now(),now())""", UUID.randomUUID(), withProfile);
        UUID withoutProfile = staff(tenant, "DOCTOR", "ACTIVE", hospital, cardiology);
        HttpResponse<String> r = call("GET", "/api/v1/administration/internal/clinicians/" + withProfile + "/signature-block?tenantId=" + tenant,
                null, serviceToken());
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        JsonNode n = json.readTree(r.body());
        assertThat(n.get("registrationNumber").asString()).isEqualTo("TEST-REG-9");
        assertThat(n.get("registrationVerified").asBoolean()).isTrue();
        assertThat(n.get("specialty").asString()).isEqualTo("TEST Cardiology");
        JsonNode none = json.readTree(call("GET", "/api/v1/administration/internal/clinicians/" + withoutProfile + "/signature-block?tenantId=" + tenant,
                null, serviceToken()).body());
        assertThat(none.path("registrationNumber").isNull() || none.path("registrationNumber").isMissingNode()).isTrue();
        assertThat(call("GET", "/api/v1/administration/internal/clinicians/" + withProfile + "/signature-block?tenantId=" + UUID.randomUUID(),
                null, serviceToken()).statusCode()).isEqualTo(404);
        assertThat(call("GET", "/api/v1/administration/internal/clinicians/" + withProfile + "/signature-block?tenantId=" + tenant,
                null, staffToken()).statusCode()).isEqualTo(403);
    }

    private Set<UUID> eligible(UUID department, List<UUID> ids) throws Exception {
        HttpResponse<String> r = call("POST", "/api/v1/administration/internal/clinicians/eligible", body(department, ids), serviceToken());
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
        JsonNode node = json.readTree(r.body());
        JsonNode list = node.has("data") ? node.get("data") : node;
        Set<UUID> out = new HashSet<>();
        list.forEach(n -> out.add(UUID.fromString(n.asString())));
        return out;
    }

    private String body(UUID department, List<UUID> ids) throws Exception {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("tenantId", tenant);
        m.put("hospitalId", hospital);
        m.put("departmentId", department);
        m.put("staffIds", ids);
        m.put("staffTypes", List.of("DOCTOR"));
        return json.writeValueAsString(m);
    }

    private HttpResponse<String> call(String method, String path, String body, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json")
                .header("X-Tenant-Id", tenant.toString()).header("X-Hospital-Id", hospital.toString());
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String serviceToken() throws Exception {
        return sign(new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString()).claim("tokenType", "SERVICE")
                .claim("authorities", List.of("internal.service")));
    }

    private String staffToken() throws Exception {
        return sign(new JWTClaimsSet.Builder().subject(UUID.randomUUID().toString())
                .claim("organizationId", tenant.toString()).claim("hospitalId", hospital.toString())
                .claim("authorities", List.of("staff.read")));
    }

    private String sign(JWTClaimsSet.Builder claims) throws Exception {
        claims.issuer(issuer).audience(java.util.List.of("moms-platform")).issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(600)));
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
