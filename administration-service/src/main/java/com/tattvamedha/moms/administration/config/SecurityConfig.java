package com.tattvamedha.moms.administration.config;

import java.nio.charset.StandardCharsets;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationConverter converter) throws Exception {
        return http.csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/info").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(converter)))
                .build();
    }

    @Bean
    JwtDecoder jwtDecoder(@Value("${moms.security.jwt-secret}") String secret,
                          @Value("${moms.security.jwt.legacy-user-hs256:false}") boolean legacyUserHs256,
                          com.tattvamedha.moms.common.security.jwt.PlatformJwtKeys keys) {
        // User tokens: RS256 from auth-service. Shared key: service tokens with internal.service only.
        return com.tattvamedha.moms.common.security.jwt.PlatformJwtDecoders.create(keys, secret, null,
                java.util.List.of("moms-platform", "administration-service"), legacyUserHs256);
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
