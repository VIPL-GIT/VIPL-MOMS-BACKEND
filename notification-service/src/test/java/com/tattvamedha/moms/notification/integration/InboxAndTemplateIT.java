package com.tattvamedha.moms.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;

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

/** Paged in-app inbox, bulk read/archive and template paging/deletion against real PostgreSQL. */
@EnabledIfEnvironmentVariable(named = "NOTIFICATION_IT_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InboxAndTemplateIT {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> System.getenv("NOTIFICATION_IT_DB_URL"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("eureka.client.enabled", () -> "false");
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Value("${moms.security.jwt-secret}") String secret;

    private UUID inboxItem(UUID user, int minutesAgo, boolean read) {
        return inboxItem(user, minutesAgo, read, "DELIVERED");
    }

    private UUID inboxItem(UUID user, int minutesAgo, boolean read, String status) {
        UUID notification = UUID.randomUUID();
        jdbc.update("insert into notifications(id,idempotency_key,notification_type,priority,status,requested_by,created_at,updated_at) values (?,?,'GENERAL','NORMAL','SENT','it',now(),now())",
                notification, "it-" + notification);
        UUID delivery = UUID.randomUUID();
        jdbc.update("""
                insert into notification_deliveries(id,notification_id,channel,destination,normalized_destination,locale,subject,body,content_type,status,max_attempts,recipient_user_id,read_at,created_at,updated_at)
                values (?,?,'IN_APP',?,?,'en',?,'Body','TEXT',?,1,?,?,now() - (? * interval '1 minute'),now())""",
                delivery, notification, user.toString(), user.toString(), "Message " + minutesAgo, status, user,
                read ? java.sql.Timestamp.from(Instant.now()) : null, minutesAgo);
        return delivery;
    }

    /**
     * Local QA 5 Dec 2026: the cancellation SMS/email needed {{reason}}, which appointment-service did not send, so the
     * whole message was refused. Every appointment template on every channel must render with exactly the variables that
     * appointment-service sends (AppointmentServiceImpl.notificationVariables; the reason only when one was given).
     */
    @Test
    void appointmentTemplatesRenderWithWhatTheAppointmentServiceSends() {
        var renderer = new com.tattvamedha.moms.notification.util.TemplateRenderer();
        var sent = java.util.Map.<String, Object>of("appointmentNumber", "APT-2026-000001", "date", "2026-12-12", "time", "10:30",
                "appointmentDate", "12 Dec 2026", "appointmentTime", "10:30 am", "doctorName", "QA Doctor One", "patientName", "QA Aarav Childtest");
        var templates = jdbc.queryForList("select code, channel, subject_template, body_template, content_type from notification_templates "
                + "where tenant_id is null and hospital_id is null and code like 'APPOINTMENT_%' and active");
        assertThat(templates).hasSizeGreaterThanOrEqualTo(12);
        for (var t : templates) {
            var type = com.tattvamedha.moms.notification.entity.enums.TemplateContentType.valueOf((String) t.get("content_type"));
            String body = renderer.render((String) t.get("body_template"), sent, type);
            renderer.render((String) t.get("subject_template"), sent, type);
            assertThat(body).as(t.get("code") + "/" + t.get("channel")).doesNotContain("{{").doesNotContain("[[");
        }
        // Online booking (5 Dec 2026): where to go, payment and "rescheduled" appear when sent.
        var rich = new java.util.HashMap<String, Object>(sent);
        rich.putAll(java.util.Map.of("hospitalName", "Medispring <Multispeciality>", "hospitalAddress", "Road 1, Hyderabad",
                "location", "OPD 2", "paymentNote", "Paid online (ref MOCK-1)", "changeNote", "Rescheduled"));
        for (var t : templates) {
            var type = com.tattvamedha.moms.notification.entity.enums.TemplateContentType.valueOf((String) t.get("content_type"));
            String body = renderer.render((String) t.get("body_template"), rich, type);
            assertThat(body).doesNotContain("{{").doesNotContain("[[");
            if ("APPOINTMENT_CONFIRMED".equals(t.get("code")) && "IN_APP".equals(t.get("channel"))) {
                assertThat(body).startsWith("Rescheduled: ").contains("at Medispring <Multispeciality>, OPD 2").contains("Paid online (ref MOCK-1)");
            }
            if ("APPOINTMENT_CONFIRMED".equals(t.get("code")) && "EMAIL".equals(t.get("channel"))) {
                assertThat(body).contains("Medispring &lt;Multispeciality&gt;").contains("Road 1, Hyderabad"); // escaped in HTML
            }
        }
    }

    /** Local QA 5 Dec 2026: patients were not told that a summary was ready, or that a family member was admitted. */
    @Test
    void summaryAndAdmissionNoticesHaveInAppAndPushTemplates() {
        var renderer = new com.tattvamedha.moms.notification.util.TemplateRenderer();
        for (String code : List.of("RECORD_SUMMARY_READY", "ADMISSION_UPDATE")) {
            for (String channel : List.of("IN_APP", "PUSH")) {
                var t = jdbc.queryForMap("select subject_template, body_template from notification_templates "
                        + "where tenant_id is null and hospital_id is null and code = ? and channel = ? and locale = 'en-IN'", code, channel);
                var vars = java.util.Map.<String, Object>of("summaryKind", "Visit summary", "update", "Admitted to hospital", "patientName", "QA Aarav Childtest");
                String body = renderer.render((String) t.get("body_template"), vars, com.tattvamedha.moms.notification.entity.enums.TemplateContentType.TEXT);
                renderer.render((String) t.get("subject_template"), vars, com.tattvamedha.moms.notification.entity.enums.TemplateContentType.TEXT);
                if (channel.equals("IN_APP")) assertThat(body).contains("QA Aarav Childtest");
                else assertThat(body).doesNotContain("QA Aarav");   // lock screen: never the patient's name
                // Without the name the in-app text still reads well.
                String plain = renderer.render((String) t.get("body_template"), java.util.Map.of("summaryKind", "Visit summary", "update", "Discharged from hospital"),
                        com.tattvamedha.moms.notification.entity.enums.TemplateContentType.TEXT);
                assertThat(plain).doesNotContain("{{").doesNotContain("[[");
            }
        }
        assertThat(com.tattvamedha.moms.notification.entity.enums.NotificationType.valueOf("RECORD_SUMMARY_READY")).isNotNull();
        assertThat(com.tattvamedha.moms.notification.entity.enums.NotificationType.valueOf("ADMISSION_UPDATE")).isNotNull();
    }

    /** Local QA 5 Dec 2026: reminders due next week, and reminders of a cancelled appointment, showed at once. */
    @Test
    void onlyDeliveredMessagesAreInTheInbox() throws Exception {
        UUID user = UUID.randomUUID();
        inboxItem(user, 5, false, "DELIVERED");
        UUID later = inboxItem(user, 1, false, "QUEUED");        // a reminder due next week
        inboxItem(user, 2, false, "CANCELLED");                  // withdrawn with its appointment
        String bearer = token(user, List.of("notification.inbox.read", "notification.inbox.update"));
        assertThat(call("GET", "/api/notifications/v1/inbox", bearer).body()).contains("\"totalElements\":1").contains("Message 5");
        assertThat(call("GET", "/api/notifications/v1/inbox/unread-count", bearer).body()).contains("\"unreadCount\":1");
        assertThat(call("POST", "/api/notifications/v1/inbox/read-all", bearer).body()).contains("\"updatedCount\":1");
        // The scheduled reminder is not marked read before it arrives.
        assertThat(jdbc.queryForObject("select read_at is null from notification_deliveries where id = ?", Boolean.class, later)).isTrue();
    }

    @Test
    void inboxIsPagedFilteredAndBulkUpdatedInTheDatabase() throws Exception {
        UUID user = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        for (int i = 0; i < 30; i++) inboxItem(user, i, i % 3 == 0);   // 10 read, 20 unread
        inboxItem(other, 1, false);
        String bearer = token(user, List.of("notification.inbox.read", "notification.inbox.update"));

        String first = call("GET", "/api/notifications/v1/inbox?size=10", bearer).body();
        assertThat(first).contains("\"totalElements\":30").contains("\"totalPages\":3").contains("Message 0");
        assertThat(first.indexOf("Message 0")).isLessThan(first.indexOf("Message 1\""));
        assertThat(call("GET", "/api/notifications/v1/inbox?filter=UNREAD&size=5", bearer).body()).contains("\"totalElements\":20");
        assertThat(call("GET", "/api/notifications/v1/inbox?filter=READ", bearer).body()).contains("\"totalElements\":10");

        assertThat(call("POST", "/api/notifications/v1/inbox/read-all", bearer).body()).contains("\"updatedCount\":20");
        assertThat(call("GET", "/api/notifications/v1/inbox/unread-count", bearer).body()).contains("\"unreadCount\":0");
        assertThat(call("POST", "/api/notifications/v1/inbox/archive-read", bearer).body()).contains("\"updatedCount\":30");
        assertThat(call("GET", "/api/notifications/v1/inbox", bearer).body()).contains("\"totalElements\":0");
        assertThat(call("GET", "/api/notifications/v1/inbox?filter=ARCHIVED", bearer).body()).contains("\"totalElements\":30");
        // Another user's inbox is untouched.
        assertThat(jdbc.queryForObject("select count(*) from notification_deliveries where recipient_user_id = ? and read_at is null", Long.class, other)).isEqualTo(1);
    }

    @Test
    void templatesArePagedAndOnlyUnusedInactiveVersionsCanBeDeleted() throws Exception {
        String admin = token(UUID.randomUUID(), List.of("platform.admin", "notification.template.manage"));
        String page = call("GET", "/api/notifications/v1/templates?size=2", admin).body();
        assertThat(page).contains("\"size\":2").contains("\"totalElements\"");

        UUID used = UUID.randomUUID();
        UUID unused = UUID.randomUUID();
        for (UUID id : List.of(used, unused)) {
            jdbc.update("insert into notification_templates(id,code,notification_type,channel,locale,body_template,content_type,active,version_number,created_by,created_at,updated_at) values (?,?,'GENERAL','EMAIL','en','Hello','TEXT',true,1,'it',now(),now())",
                    id, "IT_" + id.toString().substring(0, 8).toUpperCase());
        }
        UUID delivery = inboxItem(UUID.randomUUID(), 0, false);
        jdbc.update("update notification_deliveries set template_id = ? where id = ?", used, delivery);

        HttpResponse<String> active = call("DELETE", "/api/notifications/v1/templates/" + unused, admin);
        assertThat(active.statusCode()).isEqualTo(409);
        assertThat(active.body()).contains("DEACTIVATE_BEFORE_DELETE");

        call("POST", "/api/notifications/v1/templates/" + used + "/deactivate", admin);
        call("POST", "/api/notifications/v1/templates/" + unused + "/deactivate", admin);
        HttpResponse<String> inUse = call("DELETE", "/api/notifications/v1/templates/" + used, admin);
        assertThat(inUse.statusCode()).isEqualTo(409);
        assertThat(inUse.body()).contains("TEMPLATE_IN_USE");

        assertThat(call("DELETE", "/api/notifications/v1/templates/" + unused, admin).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from notification_templates where id = ?", Long.class, unused)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from notification_audit_events where action = 'TEMPLATE_DELETED' and details::text like ?",
                Long.class, "%" + unused + "%")).isEqualTo(1);

        HttpResponse<String> malformed = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/notifications/v1/templates"))
                .header("Authorization", "Bearer " + admin).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"channel\":\"PIGEON\"")).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(malformed.statusCode()).isEqualTo(400);
        assertThat(malformed.body()).doesNotContain("Exception", "jackson", "PIGEON");

        // A missing record is a plain 404 whose text never echoes the identifier back.
        UUID missing = UUID.randomUUID();
        HttpResponse<String> notFound = call("GET", "/api/notifications/v1/templates/" + missing, admin);
        assertThat(notFound.statusCode()).isEqualTo(404);
        // The ID may appear in "path" (the URL the client itself sent) but never in the message.
        String detail = new tools.jackson.databind.ObjectMapper().readTree(notFound.body()).path("detail").asText();
        assertThat(detail).isEqualTo("We couldn't find this message template.").doesNotContain(missing.toString());
        HttpResponse<String> badId = call("GET", "/api/notifications/v1/templates/not-a-uuid", admin);
        assertThat(badId.statusCode()).isEqualTo(400);
        String badDetail = new tools.jackson.databind.ObjectMapper().readTree(badId.body()).path("detail").asText();
        assertThat(badDetail).isNotBlank().doesNotContain("UUID", "Exception", "not-a-uuid");
        assertThat(badId.body()).doesNotContain("Exception", "java.");
    }

    private HttpResponse<String> call(String method, String path, String bearer) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Authorization", "Bearer " + bearer).method(method, HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }


    @Test
    void notificationListWorksWithAndWithoutFilters() throws Exception {
        String admin = token(UUID.randomUUID(), List.of("platform.admin", "notification.platform.read"));
        // The portal's Notifications page sends only page/size: every filter is absent (was a 500).
        HttpResponse<String> all = call("GET", "/api/notifications/v1/notifications?page=0&size=20", admin);
        assertThat(all.statusCode()).isEqualTo(200);
        HttpResponse<String> filtered = call("GET", "/api/notifications/v1/notifications?status=SENT&externalReference=abc&createdFrom=2026-01-01T00:00:00Z", admin);
        assertThat(filtered.statusCode()).isEqualTo(200);
    }

    private String token(UUID subject, List<String> authorities) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().subject(subject.toString()).issuer("moms-auth-service")
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .audience(List.of("notification-service")).claim("authorities", authorities).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }
}
