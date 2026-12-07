package com.tattvamedha.moms.auth.config;

import com.tattvamedha.moms.auth.security.PublicEndpointBearerTokenResolver;
import com.tattvamedha.moms.auth.security.RestAccessDeniedHandler;
import com.tattvamedha.moms.auth.security.RestAuthenticationEntryPoint;
import com.tattvamedha.moms.auth.security.SecurityMaintenanceFilter;
import com.tattvamedha.moms.auth.security.SessionValidationFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SessionValidationFilter sessionValidationFilter,
            SecurityMaintenanceFilter securityMaintenanceFilter,
            PublicEndpointBearerTokenResolver bearerTokenResolver,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler,
            JwtAuthenticationConverter jwtAuthenticationConverter) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(
                        SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/v1/public/healthcare-consumers/registration/**",
                                "/api/v1/auth/otp/request",
                                "/api/v1/auth/otp/verify",
                                "/api/v1/auth/first-login/setup",
                                "/api/v1/auth/password/login",
                                "/api/v1/auth/password-reset/**",
                                "/api/v1/auth/token/refresh",
                                "/api/v1/admin/staff-access/**",
                                "/actuator/health",
                                "/actuator/info",
                                "/.well-known/jwks.json",
                                "/error")
                        .permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .oauth2ResourceServer(oauth -> oauth
                        // A stale mobile bearer token must never poison OTP or
                        // first-login setup, even though those routes are permitAll.
                        .bearerTokenResolver(bearerTokenResolver)
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
                .addFilterAfter(sessionValidationFilter, BearerTokenAuthenticationFilter.class)
                .addFilterAfter(securityMaintenanceFilter, SessionValidationFilter.class);
        log.info(
                "Auth Service stateless security configured; public auth endpoints ignore stale bearer sessions");
        return http.build();
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter(
            com.tattvamedha.moms.common.authz.EffectiveAuthoritiesConverter authorities) {
        // Effective permissions of the request's hospital, resolved from the current policy (not the token's claim).
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }
}
