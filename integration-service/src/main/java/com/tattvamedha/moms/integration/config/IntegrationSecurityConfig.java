package com.tattvamedha.moms.integration.config;

import com.tattvamedha.moms.common.security.JsonSecurityErrorWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;

/**
 * The platform security chain plus one exception: ABDM gateway callbacks carry the ABDM gateway's token, not a
 * MOMS JWT, so they reach {@code AbdmCallbackController}, which authenticates them itself (and currently rejects
 * them all, because gateway-token verification needs ABDM credentials).
 */
@Configuration
public class IntegrationSecurityConfig {

    @Bean
    SecurityFilterChain integrationSecurityFilterChain(HttpSecurity http, JwtAuthenticationConverter converter,
            @Value("${moms.platform.security.public-api-docs:false}") boolean publicDocs) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll();
                    auth.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();
                    auth.requestMatchers(HttpMethod.POST, "/api/v1/integrations/abdm/callbacks/**").permitAll();
                    if (publicDocs) {
                        auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                    }
                    auth.anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth -> oauth
                        .bearerTokenResolver(momsTokensOnly())
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(JsonSecurityErrorWriter.entryPoint())
                        .accessDeniedHandler(JsonSecurityErrorWriter.accessDenied()))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(JsonSecurityErrorWriter.entryPoint())
                        .accessDeniedHandler(JsonSecurityErrorWriter.accessDenied()))
                .build();
    }

    /** ABDM callbacks carry ABDM's token, which is not a MOMS JWT: it is checked by the callback guard instead. */
    static BearerTokenResolver momsTokensOnly() {
        DefaultBearerTokenResolver standard = new DefaultBearerTokenResolver();
        return request -> request.getRequestURI().startsWith("/api/v1/integrations/abdm/callbacks/") ? null : standard.resolve(request);
    }
}
