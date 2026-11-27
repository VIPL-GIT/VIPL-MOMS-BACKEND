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
     * Creates the HS256 JWT decoder using the same secret as Auth Service.
     */
    @Bean
    public ReactiveJwtDecoder reactiveJwtDecoder() {
        String jwtSecret = securityProperties.jwtSecret();

        if (jwtSecret == null || jwtSecret.isBlank()) {
            throw new IllegalStateException(
                    "moms.security.jwt-secret must not be empty"
            );
        }

        byte[] secretBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException(
                    "moms.security.jwt-secret must contain at least 32 bytes"
            );
        }

        SecretKeySpec secretKey = new SecretKeySpec(secretBytes, "HmacSHA256");
        NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder
                .withSecretKey(secretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefault());

        log.info("Gateway HS256 JWT decoder configured secretLengthBytes={}", secretBytes.length);
        return decoder;
    }
}
