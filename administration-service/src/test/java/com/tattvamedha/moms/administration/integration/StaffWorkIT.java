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
 * MOMS Staff app endpoints of administration-service against real PostgreSQL: own roster, own leave, the hospital's
 * leave-approval queue (organisation and hospital scoped), approval through the existing decision endpoint, and
 * permission checks. Requires ADMINISTRATION_IT_DB_URL (a database this test may migrate).
 */
@EnabledIfEnvironmentVariable(named = "ADMINISTRATION_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class StaffWorkIT {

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

    UUID tenant;
    UUID hospital;
    UUID nurse;

    @BeforeEach
    void seed() {
        tenant = UUID.randomUUID();
        hospital = UUID.randomUUID();
        nurse = staff(tenant, hospital, "Asha Rani");
    }

    private UUID staff(UUID tenantId, UUID hospitalId, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into staff(id,tenant_id,employee_code,first_name,last_name,display_name,staff_type,employment_type,joining_date,status,
                                  primary_hospital_id,created_at,updated_at)
                values (?,?,?,?,?,?,'NURSE','FULL_TIME',current_date - 30,'ACTIVE',?,now(),now())""",
                id, tenantId, "E" + id.toString().substring(0, 8), name.split(" ")[0], name.split(" ")[1], name, hospitalId);
        return id;
    }

    private void shift(UUID staffId, String day, String start, String end, boolean active) {
        jdbc.update("""
                insert into staff_shift_assignments(id,staff_id,hospital_id,hospital_name,department_name,shift_name,day_of_week,start_time,end_time,
                                                    effective_from,active,created_at,updated_at)
                values (?,?,?,'Kadapa General','Ward A','Morning',?,?::time,?::time,current_date - 7,?,now(),now())""",
                UUID.randomUUID(), staffId, hospital, day, start, end, active);
    }

    private UUID leave(UUID staffId, String status, int fromInDays) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into staff_leave_records(id,staff_id,leave_type,from_date,to_date,reason,status,created_at,updated_at)
                values (?,?,'CASUAL',current_date + ?,current_date + ? + 1,'Family function',?,now(),now())""",
                id, staffId, fromInDays, fromInDays, status);
        return id;
    }

    @Test
    void staffSeeTheirOwnRosterAndLeaveOnly() throws Exception {
        shift(nurse, "WEDNESDAY", "14:00", "22:00", true);
        shift(nurse, "MONDAY", "08:00", "14:00", true);
        shift(nurse, "TUESDAY", "08:00", "14:00", false); // inactive: not shown
        UUID colleague = staff(tenant, hospital, "Ravi Kumar");
        shift(colleague, "MONDAY", "20:00", "08:00", true);
        leave(nurse, "REQUESTED", 5);
        leave(colleague, "REQUESTED", 6);

        String asNurse = token(nurse, List.of("admission.nursing.manage"));
        JsonNode shifts = get("/api/v1/administration/staff/me/shifts", asNurse, 200);
        assertThat(shifts).hasSize(2);
        assertThat(shifts.get(0).path("dayOfWeek").asText()).isEqualTo("MONDAY"); // week order, then time
        assertThat(shifts.get(1).path("dayOfWeek").asText()).isEqualTo("WEDNESDAY");
        assertThat(shifts.get(0).path("shiftName").asText()).isEqualTo("Morning");

        JsonNode leaves = get("/api/v1/administration/staff/me/leaves", asNurse, 200);
        assertThat(leaves.path("content")).hasSize(1);
        assertThat(leaves.path("content").get(0).path("staffName").asText()).isEqualTo("Asha Rani");

        // A sign-in without a staff profile gets a clear "not found", not someone else's data.
        assertThat(call("GET", "/api/v1/administration/staff/me/shifts", null, token(null, List.of())).statusCode()).isEqualTo(404);
        // A nurse cannot open the approval queue.
        assertThat(call("GET", "/api/v1/administration/leave-requests", null, asNurse).statusCode()).isEqualTo(403);
    }

    @Test
    void administratorsSeeAndDecideOnlyTheirHospitalsPendingLeave() throws Exception {
        UUID mine = leave(nurse, "REQUESTED", 3);
        leave(nurse, "APPROVED", 10);
        UUID otherHospitalStaff = staff(tenant, UUID.randomUUID(), "Meena Das");
        leave(otherHospitalStaff, "REQUESTED", 4);
        UUID otherTenantStaff = staff(UUID.randomUUID(), hospital, "Imran Khan"); // same hospital id, other organisation
        leave(otherTenantStaff, "REQUESTED", 4);
        UUID adminStaff = staff(tenant, hospital, "Lakshmi Prasad");
        String admin = token(adminStaff, List.of("administration.staff.leave.approve", "administration.staff.read"));

        JsonNode queue = get("/api/v1/administration/leave-requests", admin, 200);
        assertThat(queue.path("content")).hasSize(1);
        assertThat(queue.path("totalElements").asLong()).isEqualTo(1); // used by the portal pager and the "Leave to approve" count
        assertThat(queue.path("content").get(0).path("id").asText()).isEqualTo(mine.toString());

        // Another hospital of the same organisation cannot be requested by a hospital-scoped administrator.
        assertThat(call("GET", "/api/v1/administration/leave-requests?hospitalId=" + UUID.randomUUID(), null, admin).statusCode())
                .isEqualTo(403);

        HttpResponse<String> decided = call("PATCH", "/api/v1/administration/staff/" + nurse + "/leaves/" + mine + "/status",
                "{\"status\":\"APPROVED\",\"approverStaffId\":\"" + adminStaff + "\",\"approverDisplayName\":\"Lakshmi Prasad\",\"notes\":\"OK\"}",
                admin);
        assertThat(decided.statusCode()).as(decided.body()).isEqualTo(200);
        assertThat(get("/api/v1/administration/leave-requests", admin, 200).path("content")).isEmpty();
        assertThat(get("/api/v1/administration/leave-requests?status=APPROVED", admin, 200).path("content")).hasSize(2);
        JsonNode nurseView = get("/api/v1/administration/staff/me/leaves", token(nurse, List.of()), 200);
        assertThat(nurseView.path("content").toString()).contains("Lakshmi Prasad");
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
                .issuer(issuer).audience(java.util.List.of("moms-platform"))
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .claim("organizationId", tenant.toString())
                .claim("hospitalId", hospital.toString())
                .claim("authorities", authorities);
        if (staffId != null) claims.claim("staffId", staffId.toString());
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
