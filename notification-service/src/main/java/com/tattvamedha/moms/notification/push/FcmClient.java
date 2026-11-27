package com.tattvamedha.moms.notification.push;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Sends one message through the FCM HTTP v1 API ({@code projects/{id}/messages:send}). Every outcome is classified so
 * the caller can decide: delivered, the token is dead (revoke it), retry later, or configuration is broken.
 * Tokens are never logged in full.
 */
public class FcmClient {

    private static final Logger log = LoggerFactory.getLogger(FcmClient.class);

    public enum Outcome { SENT, INVALID_TOKEN, RETRYABLE, REJECTED, AUTH_FAILED }

    public record Result(Outcome outcome, String messageId, String errorCode, long retryAfterSeconds) {
    }

    /** A platform-neutral push: generic title/body plus small data map (IDs and deep link only). */
    public record PushMessage(String title, String body, Map<String, String> data, String androidChannel,
                              String iosSound, boolean highPriority, String webLink) {
    }

    private final FcmProperties properties;
    private final GoogleAccessTokenProvider credentials;
    private final HttpClient http;
    private final ObjectMapper json;

    public FcmClient(FcmProperties properties, GoogleAccessTokenProvider credentials, HttpClient http, ObjectMapper json) {
        this.properties = properties;
        this.credentials = credentials;
        this.http = http;
        this.json = json;
    }

    public Result send(String token, PushMessage message) {
        Result first = sendOnce(token, message);
        if (first.outcome() == Outcome.AUTH_FAILED) {
            credentials.invalidate(); // access token expired or revoked: one fresh attempt
            return sendOnce(token, message);
        }
        return first;
    }

    private Result sendOnce(String token, PushMessage m) {
        String url = properties.getSendEndpoint() + "/v1/projects/" + credentials.projectId() + "/messages:send";
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(properties.getReadTimeout())
                    .header("Authorization", "Bearer " + credentials.accessToken())
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(Map.of("message", body(token, m)))))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 200) {
                return new Result(Outcome.SENT, json.readTree(response.body()).path("name").asString(), null, 0);
            }
            String fcmCode = errorCode(response.body());
            long retryAfter = response.headers().firstValueAsLong("Retry-After").orElse(0);
            log.warn("FCM send failed status={} code={} token={}", status, fcmCode, tail(token));
            // Only FCM's own verdict on the token revokes it. A bare 404 (wrong project ID or endpoint) is a
            // configuration problem: treating it as "unregistered" would wipe every user's device on a misconfiguration.
            if ("UNREGISTERED".equals(fcmCode)
                    || (status == 400 && "INVALID_ARGUMENT".equals(fcmCode) && response.body().contains("registration token"))) {
                return new Result(Outcome.INVALID_TOKEN, null, fcmCode, 0);
            }
            if (status == 404 || status == 403) {
                log.error("FCM endpoint or project rejected the request status={} - check moms.notification.fcm.project-id", status);
                return new Result(Outcome.RETRYABLE, null, "FCM_CONFIGURATION_" + status, 0);
            }
            if (status == 401) {
                return new Result(Outcome.AUTH_FAILED, null, "UNAUTHENTICATED", 0);
            }
            if (status == 429 || status >= 500) {
                return new Result(Outcome.RETRYABLE, null, fcmCode == null ? "HTTP_" + status : fcmCode, retryAfter);
            }
            return new Result(Outcome.REJECTED, null, fcmCode == null ? "HTTP_" + status : fcmCode, 0);
        } catch (java.io.IOException e) {
            log.warn("FCM unreachable cause={} token={}", e.getClass().getSimpleName(), tail(token));
            return new Result(Outcome.RETRYABLE, null, "FCM_UNREACHABLE", 0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(Outcome.RETRYABLE, null, "INTERRUPTED", 0);
        }
    }

    Map<String, Object> body(String token, PushMessage m) {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("token", token);
        message.put("notification", Map.of("title", m.title(), "body", m.body()));
        if (m.data() != null && !m.data().isEmpty()) {
            message.put("data", m.data());
        }
        Map<String, Object> androidNotification = new LinkedHashMap<>();
        androidNotification.put("channel_id", m.androidChannel());
        androidNotification.put("sound", "default");
        message.put("android", Map.of("priority", m.highPriority() ? "HIGH" : "NORMAL", "notification", androidNotification));
        message.put("apns", Map.of(
                "headers", Map.of("apns-priority", m.highPriority() ? "10" : "5"),
                "payload", Map.of("aps", Map.of("sound", m.iosSound()))));
        if (m.webLink() != null) {
            message.put("webpush", Map.of("fcm_options", Map.of("link", m.webLink())));
        }
        return message;
    }

    private String errorCode(String body) {
        try {
            JsonNode details = json.readTree(body).path("error").path("details");
            for (JsonNode d : details) {
                if (d.hasNonNull("errorCode")) {
                    return d.get("errorCode").asString();
                }
            }
            JsonNode status = json.readTree(body).path("error").path("status");
            return status.isMissingNode() || status.isNull() ? null : status.asString();
        } catch (Exception e) {
            return null;
        }
    }

    static String tail(String token) {
        return token == null || token.length() < 8 ? "****" : "****" + token.substring(token.length() - 6);
    }
}
