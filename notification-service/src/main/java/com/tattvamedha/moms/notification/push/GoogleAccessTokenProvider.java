package com.tattvamedha.moms.notification.push;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * OAuth 2.0 access tokens for FCM (scope {@code firebase.messaging}) from Application Default Credentials:
 * <ol>
 *   <li>the service-account JSON file named by {@code GOOGLE_APPLICATION_CREDENTIALS} (RS256 JWT bearer grant), or</li>
 *   <li>the Google Cloud metadata server (when running on Google Cloud with an attached service account).</li>
 * </ol>
 * The private key is read into memory only to sign; it is never logged, returned or written anywhere. Tokens are
 * cached until one minute before expiry. No Firebase/Google client library is needed (none is available offline here).
 */
public class GoogleAccessTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(GoogleAccessTokenProvider.class);
    static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

    private final FcmProperties properties;
    private final HttpClient http;
    private final ObjectMapper json;
    private final Clock clock;
    private final Function<String, String> env;

    private volatile String cachedToken;
    private volatile Instant cachedUntil = Instant.EPOCH;
    private volatile String credentialsProjectId;

    public GoogleAccessTokenProvider(FcmProperties properties, HttpClient http, ObjectMapper json, Clock clock,
                                     Function<String, String> env) {
        this.properties = properties;
        this.http = http;
        this.json = json;
        this.clock = clock;
        this.env = env;
    }

    /** Project ID from configuration, else from the credentials file. */
    public String projectId() {
        if (properties.getProjectId() != null && !properties.getProjectId().isBlank()) {
            return properties.getProjectId();
        }
        if (credentialsProjectId == null) {
            readServiceAccount();
        }
        if (credentialsProjectId == null) {
            throw new PushConfigurationException("Set moms.notification.fcm.project-id (not found in the credentials).");
        }
        return credentialsProjectId;
    }

    public synchronized String accessToken() {
        if (cachedToken != null && clock.instant().isBefore(cachedUntil)) {
            return cachedToken;
        }
        JsonNode sa = readServiceAccount();
        Map<String, Object> token = sa != null ? fromServiceAccount(sa) : fromMetadataServer();
        cachedToken = (String) token.get("access_token");
        long expiresIn = ((Number) token.getOrDefault("expires_in", 3600)).longValue();
        cachedUntil = clock.instant().plusSeconds(Math.max(60, expiresIn - 60));
        return cachedToken;
    }

    /** Forget the cached token (after a 401 from FCM). */
    public synchronized void invalidate() {
        cachedToken = null;
        cachedUntil = Instant.EPOCH;
    }

    private JsonNode readServiceAccount() {
        String path = env.apply("GOOGLE_APPLICATION_CREDENTIALS");
        if (path == null || path.isBlank()) {
            return null;
        }
        try {
            JsonNode node = json.readTree(Files.readString(Path.of(path)));
            if (!"service_account".equals(node.path("type").asString())) {
                throw new PushConfigurationException("GOOGLE_APPLICATION_CREDENTIALS must point to a service-account key file.");
            }
            if (node.hasNonNull("project_id")) {
                credentialsProjectId = node.get("project_id").asString();
            }
            return node;
        } catch (java.io.IOException e) {
            // Never include the file content; the path alone is enough to fix it.
            throw new PushConfigurationException("Cannot read the file named by GOOGLE_APPLICATION_CREDENTIALS.");
        }
    }

    private Map<String, Object> fromServiceAccount(JsonNode sa) {
        String clientEmail = sa.path("client_email").asString();
        String tokenUri = sa.hasNonNull("token_uri") ? sa.get("token_uri").asString() : properties.getTokenEndpoint();
        if (properties.getTokenEndpoint() != null && !properties.getTokenEndpoint().equals("https://oauth2.googleapis.com/token")) {
            tokenUri = properties.getTokenEndpoint(); // explicit override (tests, private endpoint)
        }
        long now = clock.instant().getEpochSecond();
        String header = b64(json.writeValueAsBytes(Map.of("alg", "RS256", "typ", "JWT")));
        String claims = b64(json.writeValueAsBytes(Map.of("iss", clientEmail, "scope", SCOPE, "aud", tokenUri,
                "iat", now, "exp", now + 3600)));
        String unsigned = header + "." + claims;
        String assertion = unsigned + "." + b64(sign(unsigned, sa.path("private_key").asString()));
        String form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", StandardCharsets.UTF_8)
                + "&assertion=" + URLEncoder.encode(assertion, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder(URI.create(tokenUri)).timeout(properties.getReadTimeout())
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();
        return exchange(request, "service account");
    }

    private Map<String, Object> fromMetadataServer() {
        HttpRequest request = HttpRequest.newBuilder(URI.create(properties.getMetadataEndpoint()
                        + "/computeMetadata/v1/instance/service-accounts/default/token?scopes=" + SCOPE))
                .timeout(properties.getReadTimeout()).header("Metadata-Flavor", "Google").GET().build();
        return exchange(request, "metadata server");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> exchange(HttpRequest request, String source) {
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.error("FCM credential exchange failed source={} status={}", source, response.statusCode());
                throw new PushConfigurationException("Google rejected the push credentials (" + source + ", HTTP "
                        + response.statusCode() + "). Rotate or re-issue the service-account key.");
            }
            return json.readValue(response.body(), Map.class);
        } catch (java.io.IOException e) {
            throw new PushConfigurationException("No Application Default Credentials available (" + source
                    + " unreachable). Set GOOGLE_APPLICATION_CREDENTIALS.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PushConfigurationException("Interrupted while obtaining push credentials.");
        }
    }

    private static byte[] sign(String data, String pem) {
        try {
            String base64 = pem.replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "")
                    .replaceAll("\\s", "");
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(key);
            signature.update(data.getBytes(StandardCharsets.UTF_8));
            return signature.sign();
        } catch (Exception e) {
            throw new PushConfigurationException("The service-account private key could not be used.");
        }
    }

    private static String b64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
