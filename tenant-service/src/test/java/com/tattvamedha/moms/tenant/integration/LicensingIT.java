package com.tattvamedha.moms.tenant.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.tattvamedha.moms.tenant.licensing.SubscriptionService;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * Organisation subscriptions and hospital licences end to end in tenant-service (synthetic organisations only):
 * plans, assignment, the licence limit with its exact message, idempotent retries, concurrent allocations, reductions
 * below use, release, expiry / grace / renewal / suspension, features and entitlements, requests, cross-organisation
 * isolation, permission checks, legacy migration and rollback, the daily job, reports, and the care-safe expiry policy.
 */
@EnabledIfEnvironmentVariable(named = "TENANT_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LicensingIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("TENANT_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired SubscriptionService subscriptions;
    @Value("${moms.security.jwt-secret}") String secret;
    @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer;
    @Value("${moms.security.jwt-audience:tenant-service}") String audience;

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json = JsonMapper.builder().build();
    private final String marker = "Lic" + Long.toString(System.nanoTime(), 36);

    private UUID organisation(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into tenants(id,tenant_code,tenant_name,legal_name,timezone,currency,status,deleted,created_at,updated_at)
                values (?,?,?,?, 'Asia/Kolkata','INR','ACTIVE',false,now(),now())""",
                id, "T" + id.toString().substring(0, 12), name, name + " Pvt Ltd");
        return id;
    }

    private String platform() throws Exception {
        return token(null, List.of("licensing.read", "licensing.manage", "tenant.read", "tenant.update"), false);
    }

    private String orgAdmin(UUID tenant) throws Exception {
        return token(tenant, List.of("tenant.subscription.read", "tenant.license.request", "tenant.read", "tenant.update"), false);
    }

    private String service() throws Exception {
        return token(null, List.of("internal.service"), true);
    }

    private JsonNode allocate(UUID tenant, UUID hospital, String key, int expected) throws Exception {
        return send("POST", "/api/v1/internal/licensing/allocations", Map.of("tenantId", tenant.toString(), "hospitalId", hospital.toString(),
                "hospitalName", "Hospital " + hospital.toString().substring(0, 4), "idempotencyKey", key), service(), expected);
    }

    @Test
    void customerLifecycleWithLimitsExpiryRenewalAndIsolation() throws Exception {
        UUID acme = organisation(marker + " Acme Health");
        UUID other = organisation(marker + " Other Group");
        String platform = platform();

        // Plans are data: create one with two features.
        JsonNode plan = send("POST", "/api/v1/licensing/plans", Map.of("planCode", marker + "-STD", "planName", "Standard " + marker,
                "billingPeriod", "ANNUAL", "pricePerHospital", 120000, "taxPercent", 18, "graceDays", 15,
                "features", List.of("OPD_APPOINTMENTS", "LABORATORY")), platform, 201);
        String planId = plan.path("id").asText();
        assertThat(plan.path("features")).hasSize(2);

        // Organisation administrators can never manage licensing.
        send("POST", "/api/v1/licensing/plans", Map.of("planCode", "X1", "planName", "x", "billingPeriod", "ANNUAL"), orgAdmin(acme), 403);
        status("GET", "/api/v1/licensing/subscriptions", orgAdmin(acme), 403);

        // The customer buys 3 hospital licences.
        JsonNode sub = send("POST", "/api/v1/licensing/subscriptions", Map.of("tenantId", acme.toString(), "planId", planId, "licenses", 3,
                "purchaseReference", "PO-" + marker, "startsOn", LocalDate.now(ZoneId.of("Asia/Kolkata")).minusDays(30).toString()), platform, 201);
        String subId = sub.path("id").asText();
        assertThat(sub.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(sub.path("purchasedLicenses").asInt()).isEqualTo(3);
        assertThat(sub.path("price").path("total").decimalValue()).isEqualByComparingTo("424800.00"); // 3 x 120000 + 18% tax
        send("POST", "/api/v1/licensing/subscriptions", Map.of("tenantId", acme.toString(), "planId", planId, "licenses", 1), platform, 409);
        send("POST", "/api/v1/licensing/subscriptions/" + subId + "/licenses", Map.of("licenses", 10, "reason", "x"), orgAdmin(acme), 403);

        // Hospitals A, B, C take the three licences; D is refused with the exact message.
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), d = UUID.randomUUID();
        JsonNode first = allocate(acme, a, "create-" + a, 200);
        allocate(acme, b, "create-" + b, 200);
        allocate(acme, c, "create-" + c, 200);
        JsonNode refused = allocate(acme, d, "create-" + d, 409);
        assertThat(refused.path("code").asText()).isEqualTo("LICENSES_EXHAUSTED");
        assertThat(refused.path("detail").asText()).isEqualTo(
                "Your organisation has utilized all 3 purchased hospital licenses. Please purchase additional licenses or contact your service provider.");
        // A retried request (same key) gets the same licence, not a second one.
        assertThat(allocate(acme, a, "create-" + a, 200).path("allocationId").asText()).isEqualTo(first.path("allocationId").asText());

        JsonNode mine = get("/api/v1/licensing/my-organisation", orgAdmin(acme));
        assertThat(mine.path("purchasedLicenses").asInt()).isEqualTo(3);
        assertThat(mine.path("allocatedLicenses").asInt()).isEqualTo(3);
        assertThat(mine.path("availableLicenses").asInt()).isZero();
        assertThat(mine.toString()).contains("utilized all 3").doesNotContain("PO-" + marker); // no internal references

        // Two more licences: two more hospitals, and no more, even when six are created at the same moment.
        send("POST", "/api/v1/licensing/subscriptions/" + subId + "/licenses", Map.of("licenses", 5, "reason", "Customer bought 2 more"), platform, 200);
        ExecutorService pool = Executors.newFixedThreadPool(6);
        List<Callable<Integer>> burst = new ArrayList<>();
        String service = service();
        for (int i = 0; i < 6; i++) {
            UUID h = UUID.randomUUID();
            burst.add(() -> sendStatus("POST", "/api/v1/internal/licensing/allocations",
                    Map.of("tenantId", acme.toString(), "hospitalId", h.toString(), "hospitalName", "Burst", "idempotencyKey", "create-" + h), service));
        }
        int ok = 0, conflicts = 0;
        for (Future<Integer> f : pool.invokeAll(burst)) {
            int s = f.get();
            if (s == 200) ok++;
            if (s == 409) conflicts++;
        }
        pool.shutdown();
        assertThat(ok).isEqualTo(2);
        assertThat(conflicts).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from subscription_hospital_licenses where subscription_id = ?::uuid and hospital_id is not null",
                Integer.class, subId)).isEqualTo(5);

        // Cannot reduce below what is in use.
        JsonNode tooFew = send("POST", "/api/v1/licensing/subscriptions/" + subId + "/licenses", Map.of("licenses", 4, "reason", "x"), platform, 409);
        assertThat(tooFew.path("code").asText()).isEqualTo("LICENSES_IN_USE");

        // Releasing a closed hospital's licence frees it for another hospital; the allocation history stays.
        JsonNode released = send("POST", "/api/v1/internal/licensing/allocations/release",
                Map.of("tenantId", acme.toString(), "hospitalId", a.toString(), "reason", "Hospital A closed"), service, 200);
        assertThat(released.path("released").asBoolean()).isTrue();
        allocate(acme, d, "create2-" + d, 200);
        assertThat(jdbc.queryForObject("select count(*) from hospital_license_allocations where hospital_id = ? and released_at is not null",
                Integer.class, a)).isEqualTo(1);

        // Expired (end date passed, no grace): no new hospitals, organisation settings paused, records still readable.
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        send("PUT", "/api/v1/licensing/subscriptions/" + subId + "/terms", Map.of("endsOn", today.minusDays(1).toString(), "graceDays", 0,
                "reason", "Test expiry"), platform, 200);
        JsonNode expired = allocate(acme, UUID.randomUUID(), "x-" + UUID.randomUUID(), 409);
        assertThat(expired.path("code").asText()).isEqualTo("SUBSCRIPTION_NOT_ACTIVE");
        JsonNode ent = get("/api/v1/internal/licensing/entitlements/" + acme, service);
        assertThat(ent.path("status").asText()).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("select count(*) from subscription_hospital_licenses where subscription_id = ?::uuid and status = 'EXPIRED'",
                Integer.class, subId)).isEqualTo(5);
        HttpResponse<String> paused = raw("PUT", "/api/v1/tenants/" + acme, "{}", orgAdmin(acme));
        assertThat(paused.statusCode()).as(paused.body()).isEqualTo(403);
        assertThat(paused.body()).contains("SUBSCRIPTION_RESTRICTED").contains("Patient care continues");
        assertThat(raw("GET", "/api/v1/tenants/" + acme, null, orgAdmin(acme)).statusCode()).isEqualTo(200);
        assertThat(get("/api/v1/licensing/my-organisation/status", orgAdmin(acme)).path("status").asText()).isEqualTo("EXPIRED");

        // Grace period: still no new hospitals, but administration works.
        send("PUT", "/api/v1/licensing/subscriptions/" + subId + "/terms", Map.of("graceDays", 30, "reason", "Grace agreed"), platform, 200);
        assertThat(get("/api/v1/internal/licensing/entitlements/" + acme, service).path("status").asText()).isEqualTo("GRACE_PERIOD");
        allocate(acme, UUID.randomUUID(), "y-" + UUID.randomUUID(), 409);
        assertThat(raw("PUT", "/api/v1/tenants/" + acme, "{}", orgAdmin(acme)).body()).doesNotContain("SUBSCRIPTION_RESTRICTED");

        // Renewal with a payment: active again, licences back to ALLOCATED, history recorded.
        JsonNode renewed = send("POST", "/api/v1/licensing/subscriptions/" + subId + "/renew", Map.of("periods", 1,
                "payment", Map.of("amount", 708000, "taxAmount", 108000, "paidOn", today.toString(), "paymentReference", "UTR-" + marker)), platform, 200);
        assertThat(renewed.path("status").asText()).isEqualTo("ACTIVE");
        assertThat(LocalDate.parse(renewed.path("endsOn").asText())).isAfter(today);
        assertThat(renewed.path("renewals")).hasSize(1);
        assertThat(renewed.path("payments").get(0).path("paymentReference").asText()).isEqualTo("UTR-" + marker);
        assertThat(jdbc.queryForObject("select count(*) from subscription_hospital_licenses where subscription_id = ?::uuid and status = 'ALLOCATED'",
                Integer.class, subId)).isEqualTo(5);
        // The same payment reference cannot be recorded twice.
        send("POST", "/api/v1/licensing/subscriptions/" + subId + "/payments", Map.of("amount", 1, "paidOn", today.toString(),
                "paymentReference", "UTR-" + marker), platform, 409);

        // Suspension stops new hospitals; reactivation restores them.
        send("POST", "/api/v1/licensing/subscriptions/" + subId + "/suspend", Map.of("reason", "Payment overdue"), platform, 200);
        assertThat(allocate(acme, UUID.randomUUID(), "z-" + UUID.randomUUID(), 409).path("detail").asText()).contains("suspended");
        send("POST", "/api/v1/licensing/subscriptions/" + subId + "/reactivate", Map.of("reason", "Paid"), platform, 200);

        // Features: the entitlement answer follows the subscription.
        assertThat(get("/api/v1/internal/licensing/entitlements/" + acme, service).path("features").toString()).contains("LABORATORY");
        send("PUT", "/api/v1/licensing/subscriptions/" + subId + "/features", Map.of("features", List.of("OPD_APPOINTMENTS", "PATIENT_MOBILE_APP"),
                "reason", "Lab removed"), platform, 200);
        String features = get("/api/v1/internal/licensing/entitlements/" + acme, service).path("features").toString();
        assertThat(features).contains("PATIENT_MOBILE_APP").doesNotContain("LABORATORY");

        // The organisation asks for more licences; the platform approves and applies them.
        JsonNode asked = send("POST", "/api/v1/licensing/my-organisation/requests", Map.of("type", "ADDITIONAL_LICENSES", "licenses", 2,
                "message", "Opening two branches"), orgAdmin(acme), 201);
        assertThat(asked.path("requests").get(0).path("status").asText()).isEqualTo("PENDING");
        send("POST", "/api/v1/licensing/my-organisation/requests", Map.of("type", "ADDITIONAL_LICENSES", "licenses", 1), orgAdmin(acme), 409);
        String requestId = asked.path("requests").get(0).path("requestId").asText();
        send("POST", "/api/v1/licensing/requests/" + requestId + "/decision", Map.of("approve", true, "apply", true, "note", "Invoice 42"), platform, 200);
        assertThat(get("/api/v1/licensing/subscriptions/" + subId, platform).path("purchasedLicenses").asInt()).isEqualTo(7);

        // Isolation: another organisation sees only itself; the organisation id is taken from the token.
        JsonNode otherView = get("/api/v1/licensing/my-organisation", orgAdmin(other));
        assertThat(otherView.path("subscribed").asBoolean()).isFalse();
        assertThat(otherView.toString()).doesNotContain(marker + " Acme");
        status("GET", "/api/v1/licensing/subscriptions/" + subId, orgAdmin(other), 403);
        status("POST", "/api/v1/internal/licensing/allocations", orgAdmin(acme), 403);

        // No subscription: no hospitals at all.
        assertThat(allocate(other, UUID.randomUUID(), "o-" + UUID.randomUUID(), 409).path("code").asText()).isEqualTo("NO_SUBSCRIPTION");

        // Dashboard, list filters and CSV export.
        JsonNode dash = get("/api/v1/licensing/dashboard", platform);
        assertThat(dash.path("purchasedLicenses").asLong()).isGreaterThanOrEqualTo(7);
        assertThat(get("/api/v1/licensing/subscriptions?search=" + marker + "&status=ACTIVE", platform).path("content")).hasSize(1);
        HttpResponse<String> csv = raw("GET", "/api/v1/licensing/reports/utilisation.csv", null, platform);
        assertThat(csv.statusCode()).isEqualTo(200);
        assertThat(csv.body()).startsWith("Organisation,").contains(marker + " Acme Health");

        // Every step is in the history.
        String history = get("/api/v1/licensing/organisations/" + acme + "/history", platform).toString();
        for (String t : List.of("SUBSCRIPTION_CREATED", "ALLOCATED", "LICENSES_INCREASED", "RELEASED", "TERMS_CHANGED", "RENEWED", "SUSPENDED",
                "REACTIVATED", "FEATURES_CHANGED", "REQUEST_APPROVED")) {
            assertThat(history).as(t).contains(t);
        }
    }

    @Test
    void legacyMigrationIsOneTimeAndCanBeRolledBack() throws Exception {
        UUID legacy = organisation(marker + " Legacy Hospitals");
        String service = service();
        List<Map<String, Object>> hospitals = List.of(
                Map.of("hospitalId", UUID.randomUUID().toString(), "name", "Main", "status", "ACTIVE"),
                Map.of("hospitalId", UUID.randomUUID().toString(), "name", "Branch", "status", "DRAFT"),
                Map.of("hospitalId", UUID.randomUUID().toString(), "name", "Old", "status", "CLOSED"));
        JsonNode r = send("POST", "/api/v1/internal/licensing/legacy-migration", Map.of("tenantId", legacy.toString(), "hospitals", hospitals), service, 200);
        assertThat(r.path("outcome").asText()).isEqualTo("MIGRATED");
        assertThat(r.path("licensed").asInt()).isEqualTo(2);
        assertThat(r.path("skipped").asInt()).isEqualTo(1);
        JsonNode view = get("/api/v1/licensing/my-organisation", orgAdmin(legacy));
        assertThat(view.path("planCode").asText()).isEqualTo("LEGACY");
        assertThat(view.path("availableLicenses").asInt()).isZero();
        assertThat(LocalDate.parse(view.path("endsOn").asText())).isAfter(LocalDate.now().plusMonths(11));
        assertThat(view.path("features").size()).isGreaterThan(10);
        // Never twice.
        assertThat(send("POST", "/api/v1/internal/licensing/legacy-migration", Map.of("tenantId", legacy.toString(), "hospitals", hospitals), service, 200)
                .path("outcome").asText()).isEqualTo("ALREADY_MIGRATED");

        // Rollback: licences given back, subscription cancelled, records kept; it does not migrate again.
        String platform = platform();
        send("POST", "/api/v1/licensing/migration/" + legacy + "/rollback", Map.of("reason", "Wrong entitlement"), platform, 200);
        assertThat(get("/api/v1/licensing/my-organisation", orgAdmin(legacy)).path("subscribed").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from hospital_license_allocations a join tenant_subscriptions s on s.id = a.subscription_id "
                + "where s.tenant_id = ? and a.released_at is not null", Integer.class, legacy)).isEqualTo(2);
        assertThat(send("POST", "/api/v1/internal/licensing/legacy-migration", Map.of("tenantId", legacy.toString(), "hospitals", hospitals), service, 200)
                .path("outcome").asText()).isEqualTo("ALREADY_MIGRATED");

        // An organisation that already has a subscription is never given a legacy one.
        UUID modern = organisation(marker + " Modern");
        String planId = get("/api/v1/licensing/plans", platform).get(0).path("id").asText();
        JsonNode activePlan = null;
        for (JsonNode p : get("/api/v1/licensing/plans?includeInactive=false", platform)) activePlan = p;
        if (activePlan == null) {
            activePlan = send("POST", "/api/v1/licensing/plans", Map.of("planCode", marker + "-B", "planName", "Basic", "billingPeriod", "MONTHLY"), platform, 201);
        }
        assertThat(planId).isNotBlank();
        send("POST", "/api/v1/licensing/subscriptions", Map.of("tenantId", modern.toString(), "planId", activePlan.path("id").asText(), "licenses", 1), platform, 201);
        assertThat(send("POST", "/api/v1/internal/licensing/legacy-migration", Map.of("tenantId", modern.toString(), "hospitals", hospitals), service, 200)
                .path("outcome").asText()).isEqualTo("HAS_SUBSCRIPTION");
    }

    @Test
    void dailyJobWritesGraceAndExpiryAndSendsRemindersOnce() throws Exception {
        UUID org = organisation(marker + " Daily");
        String platform = platform();
        JsonNode plan = send("POST", "/api/v1/licensing/plans", Map.of("planCode", marker + "-M", "planName", "Monthly", "billingPeriod", "MONTHLY",
                "graceDays", 5), platform, 201);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        JsonNode sub = send("POST", "/api/v1/licensing/subscriptions", Map.of("tenantId", org.toString(), "planId", plan.path("id").asText(),
                "licenses", 1, "startsOn", today.minusDays(40).toString(), "endsOn", today.minusDays(2).toString()), platform, 201);
        UUID id = UUID.fromString(sub.path("id").asText());
        assertThat(sub.path("status").asText()).isEqualTo("GRACE_PERIOD"); // worked out from the dates at once
        subscriptions.syncStatuses(today);
        assertThat(jdbc.queryForObject("select status from tenant_subscriptions where id = ?", String.class, id)).isEqualTo("GRACE_PERIOD");
        subscriptions.syncStatuses(today.plusDays(10));
        assertThat(jdbc.queryForObject("select status from tenant_subscriptions where id = ?", String.class, id)).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("select count(*) from license_status_history where entity_id = ?", Integer.class, id)).isGreaterThanOrEqualTo(3);

        // Reminders: once per reminder step.
        UUID org2 = organisation(marker + " Reminder");
        JsonNode sub2 = send("POST", "/api/v1/licensing/subscriptions", Map.of("tenantId", org2.toString(), "planId", plan.path("id").asText(),
                "licenses", 1, "startsOn", today.minusDays(20).toString(), "endsOn", today.plusDays(6).toString()), platform, 201);
        subscriptions.syncStatuses(today);
        subscriptions.syncStatuses(today);
        assertThat(jdbc.queryForObject("select count(*) from license_transactions where subscription_id = ?::uuid and transaction_type = 'EXPIRY_REMINDER'",
                Integer.class, sub2.path("id").asText())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select last_reminder_days from tenant_subscriptions where id = ?::uuid", Integer.class, sub2.path("id").asText()))
                .isEqualTo(7);
    }

    // ------------------------------------------------------------------ helpers

    private JsonNode get(String path, String bearer) throws Exception {
        HttpResponse<String> r = raw("GET", path, null, bearer);
        assertThat(r.statusCode()).as(path + " -> " + r.body()).isEqualTo(200);
        return json.readTree(r.body());
    }

    private void status(String method, String path, String bearer, int expected) throws Exception {
        HttpResponse<String> r = raw(method, path, "POST".equals(method) ? "{}" : null, bearer);
        assertThat(r.statusCode()).as(method + " " + path + " -> " + r.body()).isEqualTo(expected);
    }

    private JsonNode send(String method, String path, Object body, String bearer, int expected) throws Exception {
        HttpResponse<String> r = raw(method, path, json.writeValueAsString(body), bearer);
        assertThat(r.statusCode()).as(method + " " + path + " -> " + r.body()).isEqualTo(expected);
        return r.body() == null || r.body().isBlank() ? json.createObjectNode() : json.readTree(r.body());
    }

    private int sendStatus(String method, String path, Object body, String bearer) throws Exception {
        return raw(method, path, json.writeValueAsString(body), bearer).statusCode();
    }

    private HttpResponse<String> raw(String method, String path, String body, String bearer) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json");
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private String token(UUID organisation, List<String> authorities, boolean serviceToken) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .subject(serviceToken ? "hospital-service" : UUID.randomUUID().toString())
                .issuer(issuer)
                .issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(600)))
                .audience(List.of(audience))
                .claim("authorities", authorities)
                .claim("displayName", serviceToken ? null : "Test User");
        if (serviceToken) claims.claim("tokenType", "SERVICE");
        if (organisation != null) claims.claim("organizationId", organisation.toString());
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
