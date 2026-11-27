package com.tattvamedha.moms.notification.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/** How each FCM answer is classified: only FCM's verdict on the token may revoke it. */
class FcmClientTest {

    HttpServer server;
    final AtomicInteger calls = new AtomicInteger();
    volatile int status;
    volatile String reply;
    final GoogleAccessTokenProvider credentials = mock(GoogleAccessTokenProvider.class);
    FcmClient client;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/v1/projects/p/messages:send", ex -> {
            int n = calls.incrementAndGet();
            int s = status == 401 && n > 1 ? 200 : status; // 401 once, then fine with a fresh access token
            String r = s == 200 ? "{\"name\":\"projects/p/messages/1\"}" : reply;
            byte[] b = r.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(s, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        FcmProperties props = new FcmProperties();
        props.setSendEndpoint("http://localhost:" + server.getAddress().getPort());
        when(credentials.projectId()).thenReturn("p");
        when(credentials.accessToken()).thenReturn("at");
        client = new FcmClient(props, credentials, HttpClient.newHttpClient(), new ObjectMapper());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private FcmClient.Result send() {
        return client.send("device-token-123456", new FcmClient.PushMessage("t", "b", Map.of(), "moms_general", "default", false, null));
    }

    @Test
    void unregisteredTokenIsInvalid() {
        status = 404;
        reply = "{\"error\":{\"status\":\"NOT_FOUND\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}";
        assertThat(send().outcome()).isEqualTo(FcmClient.Outcome.INVALID_TOKEN);
    }

    @Test
    void aBare404IsConfigurationNotADeadToken() {
        status = 404;
        reply = "<html>Not Found</html>";
        FcmClient.Result r = send();
        assertThat(r.outcome()).isEqualTo(FcmClient.Outcome.RETRYABLE);
        assertThat(r.errorCode()).isEqualTo("FCM_CONFIGURATION_404");
    }

    @Test
    void overloadIsRetryable() {
        status = 503;
        reply = "{\"error\":{\"status\":\"UNAVAILABLE\"}}";
        assertThat(send().outcome()).isEqualTo(FcmClient.Outcome.RETRYABLE);
    }

    @Test
    void expiredAccessTokenIsRefreshedOnce() {
        status = 401;
        reply = "{\"error\":{\"status\":\"UNAUTHENTICATED\"}}";
        assertThat(send().outcome()).isEqualTo(FcmClient.Outcome.SENT);
        verify(credentials, times(1)).invalidate();
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void bodyCarriesPlatformSoundsAndPriority() {
        Map<String, Object> body = client.body("tok", new FcmClient.PushMessage("Title", "Text", Map.of("type", "X"),
                "moms_urgent", "urgent.caf", true, "/inbox"));
        assertThat(body.toString()).contains("channel_id=moms_urgent").contains("priority=HIGH").contains("apns-priority=10")
                .contains("sound=urgent.caf").contains("link=/inbox");
    }
}
