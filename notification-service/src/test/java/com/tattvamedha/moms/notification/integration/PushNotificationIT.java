package com.tattvamedha.moms.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import com.tattvamedha.moms.notification.provider.ProviderSendRequest;
import com.tattvamedha.moms.notification.push.FcmPushProvider;
import com.tattvamedha.moms.notification.push.GoogleAccessTokenProvider;
import com.tattvamedha.moms.notification.reminder.PatientRecipientResolver;
import com.tattvamedha.moms.notification.reminder.StaffRecipientResolver;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Push end to end against real PostgreSQL and a fake FCM HTTP v1 endpoint (a real HTTP server). Google credentials are
 * stubbed: no key is used or needed by this test.
 */
@EnabledIfEnvironmentVariable(named = "NOTIFICATION_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PushNotificationIT {

    static HttpServer fcm;
    static final List<String> FCM_REQUESTS = Collections.synchronizedList(new ArrayList<>());

    static {
        try {
            fcm = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            fcm.createContext("/v1/projects/moms-test/messages:send", exchange -> {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                FCM_REQUESTS.add(body);
                int status;
                String reply;
                if (body.contains("tok-dead")) {
                    status = 404;
                    reply = "{\"error\":{\"status\":\"NOT_FOUND\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}";
                } else if (body.contains("tok-busy")) {
                    status = 503;
                    reply = "{\"error\":{\"status\":\"UNAVAILABLE\"}}";
                } else {
                    status = 200;
                    reply = "{\"name\":\"projects/moms-test/messages/m-" + FCM_REQUESTS.size() + "\"}";
                }
                byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            fcm.start();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("NOTIFICATION_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
        r.add("moms.notification.fcm.enabled", () -> "true");
        r.add("moms.notification.fcm.send-endpoint", () -> "http://localhost:" + fcm.getAddress().getPort());
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired FcmPushProvider push;
    @Value("${moms.security.jwt-secret}") String secret;
    @MockitoBean GoogleAccessTokenProvider credentials;
    @MockitoBean PatientRecipientResolver patientAccounts;
    @MockitoBean StaffRecipientResolver staffAccounts;

    static final UUID TENANT = UUID.randomUUID();
    static final UUID HOSPITAL = UUID.randomUUID();
    static final UUID OTHER_HOSPITAL = UUID.randomUUID();

    @org.junit.jupiter.api.BeforeEach
    void stubCredentials() {
        when(credentials.accessToken()).thenReturn("test-access-token");
        when(credentials.projectId()).thenReturn("moms-test");
    }

    @AfterAll
    void stop() {
        fcm.stop(0);
    }

    // ------------------------------------------------------------------ helpers

    private String token(UUID subject, List<String> authorities, Map<String, Object> claims) throws Exception {
        var b = new JWTClaimsSet.Builder().subject(subject.toString()).issuer("moms-auth-service").issueTime(new Date())
                .expirationTime(Date.from(Instant.now().plusSeconds(300))).audience(List.of("notification-service"))
                .claim("authorities", authorities);
        claims.forEach(b::claim);
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), b.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }

    private HttpResponse<String> call(String method, String path, String bearer, String json) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).header("Content-Type", "application/json")
                .method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private String patient(UUID user) throws Exception {
        return token(user, List.of("notification.inbox.read", "notification.inbox.update"), Map.of());
    }

    private String sender() throws Exception {
        return token(UUID.randomUUID(), List.of("notification.send"), Map.of());
    }

    private void register(String bearer, String fcmToken, String app) throws Exception {
        var r = call("POST", "/api/notifications/v1/devices", bearer,
                "{\"token\":\"" + fcmToken + "\",\"app\":\"" + app + "\",\"platform\":\"ANDROID\",\"deviceName\":\"Pixel\"}");
        assertThat(r.statusCode()).as(r.body()).isEqualTo(200);
    }

    private String send(UUID hospital, String type, String key, String recipientsJson, String extra) throws Exception {
        var r = call("POST", "/api/notifications/v1/notifications", sender(), """
                {"idempotencyKey":"%s","tenantId":"%s","hospitalId":"%s","type":"%s","bypassPreferences":false,
                 "commonVariables":{"patientName":"Ravi Kumar","testName":"HIV-1 antibody","appointmentDate":"20 Nov 2026","appointmentTime":"10:00 AM"},
                 %s "recipients":%s}""".formatted(key, TENANT, hospital, type, extra == null ? "" : extra + ",", recipientsJson));
        assertThat(r.statusCode()).as(r.body()).isEqualTo(202);
        return r.body();
    }

    private String deliveryStatus(String key, String channel) throws Exception {
        long end = System.currentTimeMillis() + 15_000;
        String status = null;
        while (System.currentTimeMillis() < end) {
            List<String> s = jdbc.queryForList("""
                    select d.status from notification_deliveries d join notifications n on n.id = d.notification_id
                    where n.idempotency_key = ? and d.channel = ?""", String.class, key, channel);
            status = s.isEmpty() ? null : s.get(0);
            if (status != null && !status.equals("QUEUED") && !status.equals("PROCESSING")) return status;
            Thread.sleep(200);
        }
        return status;
    }

    // ------------------------------------------------------------------ tests

    @Test
    void pushReachesActiveDevicesWithGenericTextAndDeadTokensAreRevoked() throws Exception {
        UUID user = UUID.randomUUID();
        String okToken = "tok-ok-" + UUID.randomUUID();
        String deadToken = "tok-dead-" + UUID.randomUUID();
        register(patient(user), okToken, "PATIENT");
        register(patient(user), deadToken, "PATIENT");
        // Re-registering the same token is an update, not a second device.
        register(patient(user), okToken, "PATIENT");
        assertThat(call("GET", "/api/notifications/v1/devices", patient(user), null).body()).doesNotContain(okToken);
        assertThat(jdbc.queryForObject("select count(*) from notification_device_tokens where user_id = ?", Long.class, user)).isEqualTo(2);

        String key = "push-lab-" + UUID.randomUUID();
        send(HOSPITAL, "LAB_REPORT_READY", key,
                "[{\"userId\":\"" + user + "\",\"channel\":\"PUSH\",\"destination\":\"ignored\"}]",
                "\"metadata\":{\"deepLink\":\"moms://reports/123\"}");

        assertThat(deliveryStatus(key, "PUSH")).isEqualTo("SENT");
        String sent = FCM_REQUESTS.stream().filter(b -> b.contains(okToken)).findFirst().orElseThrow();
        assertThat(sent).contains("\"title\":\"New report available\"").contains("moms://reports/123")
                .contains("\"channel_id\":\"moms_general\"").contains("\"sound\":\"default\"")
                // Nothing clinical or personal on the lock screen.
                .doesNotContain("HIV").doesNotContain("Ravi");
        assertThat(jdbc.queryForObject("select status || ':' || revoked_reason from notification_device_tokens where token_hash = encode(sha256(?::bytea), 'hex')",
                String.class, deadToken)).isEqualTo("REVOKED:FCM_UNREGISTERED");
    }

    @Test
    void aRetryNeverSendsTheSamePushToADeviceTwice() throws Exception {
        UUID user = UUID.randomUUID();
        String okToken = "tok-ok-" + UUID.randomUUID();
        register(patient(user), okToken, "PATIENT");
        String key = "push-dup-" + UUID.randomUUID();
        send(HOSPITAL, "PRESCRIPTION_READY", key, "[{\"userId\":\"" + user + "\",\"channel\":\"PUSH\",\"destination\":\"x\"}]", null);
        assertThat(deliveryStatus(key, "PUSH")).isEqualTo("SENT");
        UUID delivery = jdbc.queryForObject("""
                select d.id from notification_deliveries d join notifications n on n.id = d.notification_id
                where n.idempotency_key = ? and d.channel = 'PUSH'""", UUID.class, key);
        long before = FCM_REQUESTS.stream().filter(b -> b.contains(okToken)).count();

        // The same delivery handed to the provider again (a retry after a crash, a second instance...).
        push.send(new ProviderSendRequest(delivery, com.tattvamedha.moms.notification.entity.enums.NotificationChannel.PUSH,
                user.toString(), "t", "b", com.tattvamedha.moms.notification.entity.enums.TemplateContentType.TEXT, null,
                Map.of(), Map.of(), null, user, TENANT, HOSPITAL, UUID.randomUUID(), "PRESCRIPTION_READY", "NORMAL"));

        assertThat(FCM_REQUESTS.stream().filter(b -> b.contains(okToken)).count()).isEqualTo(before);
        assertThat(before).isEqualTo(1);
    }

    @Test
    void staffDevicesOnlyReceiveTheirOwnHospitalsPushes() throws Exception {
        UUID staff = UUID.randomUUID();
        String staffToken = "tok-ok-staff-" + UUID.randomUUID();
        register(token(staff, List.of("notification.inbox.read"), Map.of("organizationId", TENANT.toString(),
                "hospitalId", OTHER_HOSPITAL.toString())), staffToken, "STAFF");

        String wrongHospital = "push-x-" + UUID.randomUUID();
        send(HOSPITAL, "STAFF_WORKLIST_ITEM", wrongHospital, "[{\"userId\":\"" + staff + "\",\"channel\":\"PUSH\",\"destination\":\"x\"}]", null);
        assertThat(deliveryStatus(wrongHospital, "PUSH")).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("""
                select d.failure_code from notification_deliveries d join notifications n on n.id = d.notification_id
                where n.idempotency_key = ?""", String.class, wrongHospital)).isEqualTo("NO_ACTIVE_DEVICES");
        assertThat(FCM_REQUESTS.stream().noneMatch(b -> b.contains(staffToken))).isTrue();

        String ownHospital = "push-own-" + UUID.randomUUID();
        send(OTHER_HOSPITAL, "STAFF_WORKLIST_ITEM", ownHospital, "[{\"userId\":\"" + staff + "\",\"channel\":\"PUSH\",\"destination\":\"x\"}]", null);
        assertThat(deliveryStatus(ownHospital, "PUSH")).isEqualTo("SENT");
        assertThat(FCM_REQUESTS.stream().filter(b -> b.contains(staffToken)).findFirst().orElseThrow()).contains("moms_worklist");

        // Staff devices cannot be registered without a hospital sign-in.
        var r = call("POST", "/api/notifications/v1/devices", token(staff, List.of("notification.inbox.read"), Map.of()),
                "{\"token\":\"tok-x\",\"app\":\"STAFF\",\"platform\":\"IOS\"}");
        assertThat(r.statusCode()).isEqualTo(422);
        assertThat(r.body()).contains("HOSPITAL_SCOPE_REQUIRED");
    }

    @Test
    void staffAlertsReachTheResolvedStaffAndAreResolvedOnlyForTheNotificationsHospital() throws Exception {
        UUID nurse = UUID.randomUUID();
        String nurseToken = "tok-ok-nurse-" + UUID.randomUUID();
        register(token(nurse, List.of("notification.inbox.read"), Map.of("organizationId", TENANT.toString(),
                "hospitalId", HOSPITAL.toString())), nurseToken, "STAFF");
        org.mockito.Mockito.when(staffAccounts.users(org.mockito.ArgumentMatchers.eq(TENANT), org.mockito.ArgumentMatchers.eq(HOSPITAL),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("admission.nursing.manage"))).thenReturn(List.of(nurse));

        String key = "staff-admit-" + UUID.randomUUID();
        send(HOSPITAL, "STAFF_TASK_ASSIGNED", key, "[]",
                "\"metadata\":{\"audienceAuthority\":\"admission.nursing.manage\",\"deepLink\":\"momsstaff://ward\"}");

        assertThat(deliveryStatus(key, "PUSH")).isEqualTo("SENT");
        assertThat(FCM_REQUESTS.stream().filter(b -> b.contains(nurseToken)).findFirst().orElseThrow())
                .contains("momsstaff://ward").contains("\"title\":\"New task\"").doesNotContain("Ravi").doesNotContain("HIV");
        // The same alert is in the nurse's inbox.
        assertThat(jdbc.queryForObject("""
                select count(*) from notification_deliveries d join notifications n on n.id = d.notification_id
                where n.idempotency_key = ? and d.channel = 'IN_APP' and d.recipient_user_id = ?""", Long.class, key, nurse)).isEqualTo(1);
        // The lookup was made for the notification's own hospital only.
        org.mockito.Mockito.verify(staffAccounts).users(org.mockito.ArgumentMatchers.eq(TENANT), org.mockito.ArgumentMatchers.eq(HOSPITAL),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("admission.nursing.manage"));
        org.mockito.Mockito.verify(staffAccounts, org.mockito.Mockito.never()).users(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(OTHER_HOSPITAL), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void signOutAndLogOutEverywhereStopPushes() throws Exception {
        UUID user = UUID.randomUUID();
        String t1 = "tok-ok-a-" + UUID.randomUUID();
        String t2 = "tok-ok-b-" + UUID.randomUUID();
        register(patient(user), t1, "PATIENT");
        register(patient(user), t2, "PATIENT");
        assertThat(call("POST", "/api/notifications/v1/devices/unregister", patient(user), "{\"token\":\"" + t1 + "\"}").statusCode()).isEqualTo(200);
        // Someone else cannot unregister my device (and learns nothing: still 200).
        assertThat(call("POST", "/api/notifications/v1/devices/unregister", patient(UUID.randomUUID()), "{\"token\":\"" + t2 + "\"}").statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from notification_device_tokens where user_id = ? and status = 'ACTIVE'", Long.class, user)).isEqualTo(1);

        String service = token(UUID.randomUUID(), List.of("internal.service"), Map.of());
        var r = call("POST", "/internal/notifications/users/" + user + "/devices/revoke?reason=ALL_SESSIONS_REVOKED", service, null);
        assertThat(r.body()).contains("\"revoked\":1");
        assertThat(call("POST", "/internal/notifications/users/" + user + "/devices/revoke", patient(user), null).statusCode()).isEqualTo(403);
    }

    @Test
    void logOutOtherDevicesKeepsTheCurrentSessionsDevice() throws Exception {
        UUID user = UUID.randomUUID();
        UUID phoneSession = UUID.randomUUID();
        UUID tabletSession = UUID.randomUUID();
        register(token(user, List.of("notification.inbox.read"), Map.of("sessionId", phoneSession.toString())), "tok-ok-phone-" + user, "PATIENT");
        register(token(user, List.of("notification.inbox.read"), Map.of("sessionId", tabletSession.toString())), "tok-ok-tablet-" + user, "PATIENT");
        String service = token(UUID.randomUUID(), List.of("internal.service"), Map.of());

        var r = call("POST", "/internal/notifications/users/" + user + "/devices/revoke?reason=OTHER_SESSIONS_REVOKED&exceptSession=" + phoneSession, service, null);
        assertThat(r.body()).contains("\"revoked\":1");
        assertThat(jdbc.queryForObject("select session_id from notification_device_tokens where user_id = ? and status = 'ACTIVE'", UUID.class, user))
                .isEqualTo(phoneSession);
        // Signing out on the phone removes the phone's device too.
        call("POST", "/internal/notifications/users/" + user + "/devices/revoke?reason=SIGNED_OUT&session=" + phoneSession, service, null);
        assertThat(jdbc.queryForObject("select count(*) from notification_device_tokens where user_id = ? and status = 'ACTIVE'", Long.class, user)).isZero();
    }

    @Test
    void pushTemplatesCannotUsePrivateFields() throws Exception {
        String admin = token(UUID.randomUUID(), List.of("platform.admin"), Map.of());
        var r = call("POST", "/api/notifications/v1/templates", admin, """
                {"code":"LEAKY_PUSH","type":"LAB_REPORT_READY","channel":"PUSH","locale":"en-IN","subjectTemplate":"Report",
                 "bodyTemplate":"Your {{testName}} result is ready","contentType":"TEXT","active":true}""");
        assertThat(r.statusCode()).isEqualTo(422);
        assertThat(r.body()).contains("PUSH_TEMPLATE_PRIVATE_FIELD");
    }

    @Test
    void confirmedAppointmentSchedulesTheHospitalsRemindersAndCancellingRemovesThem() throws Exception {
        String hospitalAdmin = token(UUID.randomUUID(), List.of("notification.settings.manage"),
                Map.of("organizationId", TENANT.toString(), "hospitalId", HOSPITAL.toString()));
        var put = call("PUT", "/api/notifications/v1/reminder-settings/appointment", hospitalAdmin,
                "{\"enabled\":true,\"offsetsMinutes\":[120,1440],\"channels\":[\"PUSH\",\"IN_APP\"],\"quietStart\":\"21:00\",\"quietEnd\":\"07:00\"}");
        assertThat(put.statusCode()).as(put.body()).isEqualTo(200);
        assertThat(put.body()).contains("\"offsetsMinutes\":[1440,120]").contains("\"hospitalDefault\":false");

        UUID patientId = UUID.randomUUID();
        UUID appUser = UUID.randomUUID();
        register(patient(appUser), "tok-ok-r-" + UUID.randomUUID(), "PATIENT");
        when(patientAccounts.appAccounts(eq(TENANT), eq(patientId))).thenReturn(List.of(appUser));
        Instant at = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(3).atTime(LocalTime.of(8, 0))
                .atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        String reference = "Appointment:" + UUID.randomUUID();
        String key = "appt-" + UUID.randomUUID();
        send(HOSPITAL, "APPOINTMENT_CONFIRMED", key, "[]", """
                "externalReference":"%s","metadata":{"patientId":"%s","appointmentAt":"%s"}""".formatted(reference, patientId, at));

        // The confirmation itself goes to the patient's app account (push + inbox), no SMS number was given.
        assertThat(jdbc.queryForList("""
                select d.channel from notification_deliveries d join notifications n on n.id = d.notification_id
                where n.idempotency_key = ? order by d.channel""", String.class, key)).containsExactly("IN_APP", "PUSH");
        // Two reminders: 1 day before (08:00, outside quiet hours) and 2 hours before (06:00 is quiet → 07:00).
        List<Map<String, Object>> reminders = jdbc.queryForList("""
                select idempotency_key, scheduled_at from notifications where external_reference = ? and notification_type = 'APPOINTMENT_REMINDER'
                order by scheduled_at""", reference);
        assertThat(reminders).hasSize(2);
        assertThat(((java.sql.Timestamp) reminders.get(0).get("scheduled_at")).toInstant()).isEqualTo(at.minus(Duration.ofDays(1)));
        assertThat(((java.sql.Timestamp) reminders.get(1).get("scheduled_at")).toInstant()).isEqualTo(at.minus(Duration.ofHours(1)));
        assertThat(jdbc.queryForObject("""
                select count(*) from notification_deliveries d join notifications n on n.id = d.notification_id
                where n.external_reference = ? and n.notification_type = 'APPOINTMENT_REMINDER' and d.status = 'QUEUED'""",
                Long.class, reference)).isEqualTo(4);
        // Confirming again (outbox redelivery) creates nothing new.
        send(HOSPITAL, "APPOINTMENT_CONFIRMED", key, "[]", """
                "externalReference":"%s","metadata":{"patientId":"%s","appointmentAt":"%s"}""".formatted(reference, patientId, at));
        assertThat(jdbc.queryForObject("select count(*) from notifications where external_reference = ? and notification_type = 'APPOINTMENT_REMINDER'",
                Long.class, reference)).isEqualTo(2);

        send(HOSPITAL, "APPOINTMENT_CANCELLED", "cancel-" + UUID.randomUUID(), "[]", """
                "externalReference":"%s","metadata":{"patientId":"%s"}""".formatted(reference, patientId));
        assertThat(jdbc.queryForList("select distinct status from notifications where external_reference = ? and notification_type = 'APPOINTMENT_REMINDER'",
                String.class, reference)).containsExactly("CANCELLED");
    }
}
