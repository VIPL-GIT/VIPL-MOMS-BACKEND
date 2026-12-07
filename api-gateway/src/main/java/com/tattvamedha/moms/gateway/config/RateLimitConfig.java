package com.tattvamedha.moms.gateway.config;

import java.net.InetSocketAddress;
import java.util.Optional;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

/** Rate-limit key: authenticated subject when present, otherwise the client IP (login / OTP endpoints). */
@Configuration
public class RateLimitConfig {

    @Bean
    @org.springframework.context.annotation.Primary
    KeyResolver principalOrIpKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .map(p -> "user:" + p.getName())
                .switchIfEmpty(Mono.fromSupplier(() -> "ip:" + Optional.ofNullable(exchange.getRequest().getRemoteAddress())
                        .map(InetSocketAddress::getAddress).map(Object::toString).orElse("unknown")));
    }

    /** Public discovery: always per client IP (anonymous browsing and searching), separate bucket from the default. */
    @Bean
    KeyResolver publicDiscoveryKeyResolver() {
        return exchange -> Mono.just("discovery-ip:" + Optional.ofNullable(exchange.getRequest().getRemoteAddress())
                .map(InetSocketAddress::getAddress).map(Object::toString).orElse("unknown"));
    }
}
