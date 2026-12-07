package com.tattvamedha.moms.administration.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import com.tattvamedha.moms.administration.notification.StaffNotificationRelay;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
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
 * Leave self-service and leave notifications against PostgreSQL: staff apply for and withdraw leave, approvers are
 * notified of new requests, staff of decisions; events are written in the same transaction (outbox), deduplicated
 * by key, carry no leave reason, and are relayed to notification-service with retries.
 */
@EnabledIfEnvironmentVariable(named = "ADMINISTRATION_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LeaveNotificationIT {

    static final List<String> RECEIVED = new CopyOnWriteArrayList<>();
    static final List<String> AUTH_HEADERS = new CopyOnWriteArrayList<>();
    static final AtomicInteger FAIL_NEXT = new AtomicInteger();
    static HttpServer stub;

    static synchronized int stubPort() {
        if (stub == null) {
            try {
                stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            stub.createContext("/api/notifications/v1/notifications", ex -> {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                AUTH_HEADERS.add(String.valueOf(ex.getRequestHeaders().getFirst("Authorization")));
                int status = FAIL_NEXT.getAndUpdate(n -> Math.max(0, n - 1)) > 0 ? 503 : 202;
                if (status == 202) RECEIVED.add(body);
                ex.sendResponseHeaders(status, -1);
                ex.close();
            });
            stub.start();
        }
        return stub.getAddress().getPort();
    }

    @AfterAll
    static void stop() {
        if (stub != null) stub.stop(0);
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("ADMINISTRATION_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.services.notification.base-url", () -> "http://127.0.0.1:" + stubPort());
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired StaffNotificationRelay relay;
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
        RECEIVED.clear();
        AUTH_HEADERS.clear();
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


    private Map<String, Object> outbox(String key) {
        return jdbc.queryForMap("SELECT * FROM administration_notification_outbox WHERE idempotency_key = ?", key);
    }

    private String body(LocalDate from, LocalDate to) {
        return "{\"leaveType\":\"CASUAL\",\"fromDate\":\"" + from + "\",\"toDate\":\"" + to
                + "\",\"reason\":\"Sister's wedding in Tirupati\"}";
    }

    @Test
    void staffApplyAndWithdrawLeaveAndApproversAreNotified() throws Exception {
        String asNurse = token(nurse, List.of());
        LocalDate from = LocalDate.now().plusDays(7);
        HttpResponse<String> created = call("POST", "/api/v1/administration/staff/me/leaves", body(from, from.plusDays(2)), asNurse);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        String leaveId = json.readTree(created.body()).path("id").asText();
        assertThat(json.readTree(created.body()).path("status").asText()).isEqualTo("REQUESTED");

        Map<String, Object> submitted = outbox("leave-submitted:" + leaveId);
        JsonNode p = json.readTree((String) submitted.get("payload"));
        assertThat(p.path("type").asText()).isEqualTo("STAFF_APPROVAL_REQUIRED");
        assertThat(p.path("hospitalId").asText()).isEqualTo(hospital.toString());
        assertThat(p.path("metadata").path("audienceAuthority").asText()).isEqualTo("administration.staff.leave.approve");
        assertThat(p.toString()).doesNotContain("Tirupati");   // no leave reason in notifications

        // Overlapping dates, past dates and reversed dates are refused with clear messages.
        assertThat(call("POST", "/api/v1/administration/staff/me/leaves", body(from.plusDays(1), from.plusDays(4)), asNurse).statusCode()).isEqualTo(409);
        assertThat(call("POST", "/api/v1/administration/staff/me/leaves", body(LocalDate.now().minusDays(1), LocalDate.now()), asNurse).statusCode()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/administration/staff/me/leaves", body(from.plusDays(9), from.plusDays(8)), asNurse).statusCode()).isEqualTo(400);

        // Someone else cannot withdraw it.
        UUID colleague = staff(tenant, hospital, "Ravi Kumar");
        assertThat(call("POST", "/api/v1/administration/staff/me/leaves/" + leaveId + "/withdraw", null, token(colleague, List.of())).statusCode()).isEqualTo(404);

        HttpResponse<String> withdrawn = call("POST", "/api/v1/administration/staff/me/leaves/" + leaveId + "/withdraw", null, asNurse);
        assertThat(withdrawn.statusCode()).as(withdrawn.body()).isEqualTo(200);
        assertThat(json.readTree(withdrawn.body()).path("status").asText()).isEqualTo("CANCELLED");
        assertThat(json.readTree((String) outbox("leave-withdrawn:" + leaveId).get("payload")).path("type").asText())
                .isEqualTo("STAFF_LEAVE_WITHDRAWN");
        assertThat(call("POST", "/api/v1/administration/staff/me/leaves/" + leaveId + "/withdraw", null, asNurse).statusCode()).isEqualTo(409);
    }

    @Test
    void decisionsNotifyTheStaffMemberOnceAndAreRelayedWithRetries() throws Exception {
        LocalDate from = LocalDate.now().plusDays(3);
        String leaveId = json.readTree(call("POST", "/api/v1/administration/staff/me/leaves", body(from, from),
                token(nurse, List.of())).body()).path("id").asText();
        UUID adminStaff = staff(tenant, hospital, "Lakshmi Prasad");
        String admin = token(adminStaff, List.of("administration.staff.leave.approve", "administration.staff.read"));
        String decision = "{\"status\":\"REJECTED\",\"approverStaffId\":\"" + adminStaff + "\",\"approverDisplayName\":\"Lakshmi Prasad\",\"notes\":\"Short staffed\"}";
        assertThat(call("PATCH", "/api/v1/administration/staff/" + nurse + "/leaves/" + leaveId + "/status", decision, admin).statusCode()).isEqualTo(200);
        assertThat(call("PATCH", "/api/v1/administration/staff/" + nurse + "/leaves/" + leaveId + "/status", decision, admin).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM administration_notification_outbox WHERE idempotency_key = ?",
                Integer.class, "leave-decided:" + leaveId + ":REJECTED")).isEqualTo(1);
        JsonNode p = json.readTree((String) outbox("leave-decided:" + leaveId + ":REJECTED").get("payload"));
        assertThat(p.path("type").asText()).isEqualTo("STAFF_LEAVE_DECIDED");
        assertThat(p.path("metadata").path("staffIds").get(0).asText()).isEqualTo(nurse.toString());
        assertThat(p.path("commonVariables").path("decision").asText()).isEqualTo("rejected");
        assertThat(p.toString()).doesNotContain("Short staffed");

        // Relay: notification-service down once, then up. Nothing is lost; each message is sent once.
        jdbc.update("UPDATE administration_notification_outbox SET status = 'SENT' WHERE idempotency_key NOT LIKE ?", "%" + leaveId + "%");
        FAIL_NEXT.set(1);
        int first = relay.relayBatch(10);
        Map<String, Object> afterFailure = outbox("leave-submitted:" + leaveId);
        jdbc.update("UPDATE administration_notification_outbox SET next_attempt_at = NOW() WHERE status = 'PENDING'");
        int second = relay.relayBatch(10);
        assertThat(first + second).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM administration_notification_outbox WHERE idempotency_key LIKE ? AND status = 'SENT'",
                Integer.class, "%" + leaveId + "%")).isEqualTo(2);
        assertThat(RECEIVED).hasSize(2);
        assertThat(AUTH_HEADERS).allMatch(h -> h.startsWith("Bearer "));
        // One failed attempt plus two successful ones.
        assertThat(jdbc.queryForObject("SELECT SUM(attempts) FROM administration_notification_outbox WHERE idempotency_key LIKE ?",
                Integer.class, "%" + leaveId + "%")).isEqualTo(3);
        assertThat(afterFailure.get("status")).isIn("PENDING", "SENT");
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
