package com.tattvamedha.moms.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.gateway.exception.GatewayErrorResponseWriter;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.ReactiveValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** The gateway answers session checks from the sign-outs auth-service publishes to Redis (scale update, 6 Dec 2026). */
class SessionRevocationRedisTest {

    private final String sessionId = UUID.randomUUID().toString();

    @SuppressWarnings("unchecked")
    private SessionRevocationFilter filter(String revokedValue, String feedValue) {
        ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
        ReactiveValueOperations<String, String> ops = mock(ReactiveValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.multiGet(anyList())).thenReturn(Mono.just(Arrays.asList(revokedValue, feedValue)));
        ObjectProvider<WebClient.Builder> builders = mock(ObjectProvider.class);
        when(builders.getIfAvailable(org.mockito.ArgumentMatchers.any())).thenReturn(WebClient.builder());
        ObjectProvider<ReactiveStringRedisTemplate> redisProvider = mock(ObjectProvider.class);
        when(redisProvider.getIfAvailable()).thenReturn(redis);
        // auth-service is unreachable in this test: any live check is "unavailable".
        return new SessionRevocationFilter(builders, mock(ObjectProvider.class),
                new GatewayErrorResponseWriter(new com.fasterxml.jackson.databind.ObjectMapper()),
                true, false, 20, "http://127.0.0.1:9", redisProvider, true);
    }

    private ServerWebExchange exchange(MockServerHttpRequest request) {
        Jwt jwt = Jwt.withTokenValue("t-" + UUID.randomUUID()).header("alg", "RS256").claim("sessionId", sessionId)
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(600)).build();
        return MockServerWebExchange.from(request).mutate().principal(Mono.just(new JwtAuthenticationToken(jwt))).build();
    }

    private int run(SessionRevocationFilter f, ServerWebExchange exchange) {
        AtomicInteger passed = new AtomicInteger();
        GatewayFilterChain chain = ex -> {
            passed.incrementAndGet();
            return Mono.empty();
        };
        f.filter(exchange, chain).block();
        return passed.get();
    }

    @Test
    void aPublishedSignOutIsRejectedWithoutAskingAuthService() {
        ServerWebExchange ex = exchange(MockServerHttpRequest.get("/api/v1/patients").build());
        assertThat(run(filter("1", "1"), ex)).isZero();
        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void whenTheFeedIsLiveAnActiveSessionPassesEvenForChanges() {
        ServerWebExchange ex = exchange(MockServerHttpRequest.post("/api/v1/patients").build());
        assertThat(run(filter(null, "1"), ex)).isEqualTo(1);
    }

    @Test
    void withoutTheFeedMarkerChangesFallBackToTheLiveCheckAndFailClosed() {
        ServerWebExchange ex = exchange(MockServerHttpRequest.post("/api/v1/patients").build());
        assertThat(run(filter(null, null), ex)).isZero();
        assertThat(ex.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
