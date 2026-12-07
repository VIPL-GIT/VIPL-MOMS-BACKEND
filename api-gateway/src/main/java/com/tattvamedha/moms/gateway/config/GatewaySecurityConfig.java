package com.tattvamedha.moms.gateway.config;

import java.nio.charset.StandardCharsets;

import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;

import com.tattvamedha.moms.gateway.security.GatewayAccessDeniedHandler;
import com.tattvamedha.moms.gateway.security.GatewayAuthenticationEntryPoint;

/**
 * Central reactive security configuration for the MOMS API Gateway.
 *
 * <p>Public endpoint patterns are maintained in {@code application.yml}.
 * Every endpoint not explicitly listed as public requires a valid Bearer JWT.</p>
 */
@Configuration
@EnableConfigurationProperties(GatewaySecurityProperties.class)
public class GatewaySecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(GatewaySecurityConfig.class);

    private final GatewaySecurityProperties securityProperties;
    private final GatewayAuthenticationEntryPoint authenticationEntryPoint;
    private final GatewayAccessDeniedHandler accessDeniedHandler;

    public GatewaySecurityConfig(
            GatewaySecurityProperties securityProperties,
            GatewayAuthenticationEntryPoint authenticationEntryPoint,
            GatewayAccessDeniedHandler accessDeniedHandler) {

        this.securityProperties = securityProperties;
        this.authenticationEntryPoint = authenticationEntryPoint;
        this.accessDeniedHandler = accessDeniedHandler;
    }

    /**
     * Configures stateless API Gateway authorization.
     */
    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        String[] publicPaths = securityProperties.publicPaths().toArray(String[]::new);

        if (publicPaths.length == 0) {
            throw new IllegalStateException(
                    "At least one moms.security.public-paths entry is required"
            );
        }

        log.info("Configuring gateway security publicPathCount={}", publicPaths.length);
        if (log.isDebugEnabled()) {
            securityProperties.publicPaths().forEach(path ->
                    log.debug("Gateway public path configured pattern={}", path));
        }

        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                // Security headers (6 Dec 2026). Spring adds nosniff, frame DENY and no-store caching by default and
                // skips any header a service already set, so nothing is sent twice. Added: a strict policy for API
                // responses, no referrer, no device features, and HSTS (sent on HTTPS requests only).
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "frame-ancestors 'none'; base-uri 'none'; form-action 'none'"))
                        .referrerPolicy(referrer -> referrer.policy(
                                org.springframework.security.web.server.header.ReferrerPolicyServerHttpHeadersWriter.ReferrerPolicy.NO_REFERRER))
                        .permissionsPolicy(permissions -> permissions.policy(
                                "camera=(), microphone=(), geolocation=(), payment=(), usb=()"))
                        .hsts(hsts -> hsts.maxAge(java.time.Duration.ofDays(365)).includeSubdomains(true)))
                .authorizeExchange(authorize -> authorize
                        // Service-to-service endpoints are never reachable from outside the cluster.
                        .pathMatchers("/api/v1/*/internal/**", "/api/v1/internal/**", "/api/*/v1/internal/**")
                        .denyAll()
                        .pathMatchers(HttpMethod.OPTIONS, "/**")
                        .permitAll()
                        .pathMatchers(publicPaths)
                        .permitAll()
                        .anyExchange()
                        .authenticated()
                )
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                        .jwt(jwt -> {
                        })
                )
                .build();
    }

    /**
     * Token check (6 Dec 2026): RS256 user tokens verified with auth-service's public keys; the shared secret only
     * for service tokens limited to internal.service. Issuer and audience are now checked here too.
     */
    @Bean
    public ReactiveJwtDecoder reactiveJwtDecoder(
            org.springframework.beans.factory.ObjectProvider<org.springframework.web.reactive.function.client.WebClient.Builder> builders,
            org.springframework.beans.factory.ObjectProvider<org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerExchangeFilterFunction> loadBalancer,
            @org.springframework.beans.factory.annotation.Value("${moms.security.jwt.public-jwks:}") String staticJwks,
            @org.springframework.beans.factory.annotation.Value("${moms.security.jwt.jwks-uri:lb://auth-service/.well-known/jwks.json}") String jwksUri,
            @org.springframework.beans.factory.annotation.Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer,
            @org.springframework.beans.factory.annotation.Value("${moms.security.jwt.audience:moms-platform}") String audience,
            @org.springframework.beans.factory.annotation.Value("${moms.security.jwt.legacy-user-hs256:false}") boolean legacyUserHs256) {
        String jwtSecret = securityProperties.jwtSecret();
        if (jwtSecret == null || jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("moms.security.jwt-secret must contain at least 32 bytes");
        }
        java.util.function.Supplier<String> fetcher = null;
        if (jwksUri != null && !jwksUri.isBlank()) {
            var b = builders.getIfAvailable(org.springframework.web.reactive.function.client.WebClient::builder).clone();
            String url = jwksUri;
            if (jwksUri.startsWith("lb://")) {
                var lb = loadBalancer.getIfAvailable();
                if (lb == null) {
                    throw new IllegalStateException("lb:// JWKS URL needs Spring Cloud LoadBalancer");
                }
                b.filter(lb);
                url = jwksUri.replaceFirst("^lb://", "http://");
            }
            var client = b.build();
            String target = url;
            fetcher = () -> client.get().uri(target).retrieve().bodyToMono(String.class).block(java.time.Duration.ofSeconds(3));
        }
        log.info("Gateway token decoder configured: RS256 user tokens, shared key for internal service tokens only");
        return new com.tattvamedha.moms.gateway.security.GatewayJwtDecoder(staticJwks, fetcher, jwtSecret, issuer, audience, legacyUserHs256);
    }
}
