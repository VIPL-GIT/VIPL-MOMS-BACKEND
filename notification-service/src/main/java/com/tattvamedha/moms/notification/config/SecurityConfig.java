package com.tattvamedha.moms.notification.config;

import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationConverter converter) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/actuator/health",
                                "/actuator/info",
                                "/api/notifications/v1/module-info").permitAll()
                        .requestMatchers("/api/notifications/v1/provider-webhooks/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
                .build();
    }

    @Bean
    JwtDecoder jwtDecoder(
            @Value("${moms.security.jwt-secret}") String secret,
            @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer,
            @Value("${moms.security.jwt-audience:notification-service}") String audience,
            @Value("${moms.security.jwt.legacy-user-hs256:false}") boolean legacyUserHs256,
            com.tattvamedha.moms.common.security.jwt.PlatformJwtKeys keys) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("moms.security.jwt-secret must contain at least 32 bytes");
        }
        // User tokens and auth-service's notification tokens: RS256. Shared key: service tokens with internal.service only.
        return com.tattvamedha.moms.common.security.jwt.PlatformJwtDecoders.create(keys, secret, issuer, audience, legacyUserHs256);
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter(
            com.tattvamedha.moms.common.authz.EffectiveAuthoritiesConverter authorities) {
        // Effective permissions of the request's hospital, resolved by auth-service (not the token's claim).
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }
}
