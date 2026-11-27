package com.tattvamedha.moms.notification.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Application Default Credentials without Google libraries: a throw-away RSA key generated for the test (never a real
 * key), a fake token endpoint that verifies the RS256 assertion, caching, invalidation and the metadata-server path.
 */
class GoogleAccessTokenProviderTest {

    @TempDir Path dir;
    final ObjectMapper json = new ObjectMapper();
    HttpServer server;
    final List<String> assertions = new ArrayList<>();
    final List<String> metadataFlavor = new ArrayList<>();
    KeyPair keys;

    @BeforeEach
    void start() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        keys = g.generateKeyPair();
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/token", ex -> {
            String form = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            for (String part : form.split("&")) {
                if (part.startsWith("assertion=")) assertions.add(URLDecoder.decode(part.substring(10), StandardCharsets.UTF_8));
            }
            reply(ex, "{\"access_token\":\"ya29.sa-" + assertions.size() + "\",\"expires_in\":3600}");
        });
        server.createContext("/computeMetadata/v1/instance/service-accounts/default/token", ex -> {
            metadataFlavor.add(ex.getRequestHeaders().getFirst("Metadata-Flavor"));
            reply(ex, "{\"access_token\":\"ya29.metadata\",\"expires_in\":3600}");
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static void reply(com.sun.net.httpserver.HttpExchange ex, String body) throws java.io.IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(200, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    private FcmProperties props() {
        FcmProperties p = new FcmProperties();
        p.setTokenEndpoint("http://localhost:" + server.getAddress().getPort() + "/token");
        p.setMetadataEndpoint("http://localhost:" + server.getAddress().getPort());
        return p;
    }

    private Path serviceAccountFile() throws Exception {
        String pem = "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder().encodeToString(keys.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        Path f = dir.resolve("sa.json");
        Files.writeString(f, json.writeValueAsString(Map.of("type", "service_account", "project_id", "moms-test",
                "client_email", "push@moms-test.iam.gserviceaccount.com", "private_key", pem,
                "token_uri", "https://oauth2.googleapis.com/token")));
        return f;
    }

    @Test
    void serviceAccountFileGivesASignedJwtBearerGrantAndTheTokenIsCached() throws Exception {
        Path file = serviceAccountFile();
        var provider = new GoogleAccessTokenProvider(props(), HttpClient.newHttpClient(), json, Clock.systemUTC(),
                name -> name.equals("GOOGLE_APPLICATION_CREDENTIALS") ? file.toString() : null);

        assertThat(provider.accessToken()).isEqualTo("ya29.sa-1");
        assertThat(provider.accessToken()).isEqualTo("ya29.sa-1"); // cached: no second exchange
        assertThat(assertions).hasSize(1);
        assertThat(provider.projectId()).isEqualTo("moms-test");

        String[] jwt = assertions.get(0).split("\\.");
        Signature verify = Signature.getInstance("SHA256withRSA");
        verify.initVerify(keys.getPublic());
        verify.update((jwt[0] + "." + jwt[1]).getBytes(StandardCharsets.UTF_8));
        assertThat(verify.verify(Base64.getUrlDecoder().decode(jwt[2]))).isTrue();
        JsonNode claims = json.readTree(Base64.getUrlDecoder().decode(jwt[1]));
        assertThat(claims.get("iss").asString()).isEqualTo("push@moms-test.iam.gserviceaccount.com");
        assertThat(claims.get("scope").asString()).isEqualTo(GoogleAccessTokenProvider.SCOPE);
        assertThat(claims.get("exp").asLong() - claims.get("iat").asLong()).isEqualTo(3600);

        provider.invalidate(); // FCM answered 401
        assertThat(provider.accessToken()).isEqualTo("ya29.sa-2");
    }

    @Test
    void withoutAKeyFileTheMetadataServerIsUsed() {
        FcmProperties p = props();
        p.setProjectId("moms-prod");
        var provider = new GoogleAccessTokenProvider(p, HttpClient.newHttpClient(), json, Clock.systemUTC(), name -> null);
        assertThat(provider.accessToken()).isEqualTo("ya29.metadata");
        assertThat(metadataFlavor).containsExactly("Google");
        assertThat(provider.projectId()).isEqualTo("moms-prod");
    }

    @Test
    void aBadCredentialsFileGivesAClearErrorWithoutItsContents() throws Exception {
        Path f = dir.resolve("user.json");
        Files.writeString(f, "{\"type\":\"authorized_user\",\"client_secret\":\"s3cr3t-value\"}");
        var provider = new GoogleAccessTokenProvider(props(), HttpClient.newHttpClient(), json, Clock.systemUTC(),
                name -> f.toString());
        assertThatThrownBy(provider::accessToken).isInstanceOf(PushConfigurationException.class)
                .hasMessageContaining("service-account key file").hasMessageNotContaining("s3cr3t");
    }
}
