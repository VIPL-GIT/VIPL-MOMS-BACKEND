package com.tattvamedha.moms.common.config;

import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ConstraintMessageCatalog;
import com.tattvamedha.moms.common.exception.GlobalApiExceptionHandler;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.outbox.IdempotencyGuard;
import com.tattvamedha.moms.common.outbox.OutboxRelay;
import com.tattvamedha.moms.common.outbox.OutboxService;
import com.tattvamedha.moms.common.security.HospitalDirectory;
import com.tattvamedha.moms.common.security.JsonSecurityErrorWriter;
import com.tattvamedha.moms.common.security.RemoteHospitalDirectory;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import com.tattvamedha.moms.common.web.CorrelationIdFilter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Platform conventions for MOMS business services. Activated only when {@code moms.platform.enabled=true}, so
 * services with their own security/exception setup (auth-service) are unaffected by this library being present.
 */
@AutoConfiguration
@EnableScheduling
@EnableMethodSecurity
@ConditionalOnProperty(prefix = "moms.platform", name = "enabled", havingValue = "true")
public class MomsPlatformAutoConfiguration {

    // ------------------------------------------------------------------ web / errors

    @Bean
    FilterRegistrationBean<CorrelationIdFilter> momsCorrelationIdFilter(
            @Value("${spring.application.name}") String serviceName) {
        var bean = new FilterRegistrationBean<>(new CorrelationIdFilter(serviceName));
        bean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return bean;
    }

    @Bean
    @ConditionalOnMissingBean
    ConstraintMessageCatalog constraintMessageCatalog() {
        return ConstraintMessageCatalog.of(Map.of());
    }

    @Bean
    GlobalApiExceptionHandler globalApiExceptionHandler(ConstraintMessageCatalog catalog) {
        return new GlobalApiExceptionHandler(catalog);
    }

    // ------------------------------------------------------------------ security

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    SecurityFilterChain momsSecurityFilterChain(HttpSecurity http, JwtAuthenticationConverter converter,
            @Value("${moms.platform.security.public-api-docs:false}") boolean publicDocs,
            @Value("${moms.platform.security.public-get-paths:}") String[] publicGetPaths) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll();
                    auth.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();
                    if (publicDocs) {
                        auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll();
                    }
                    // Read-only public endpoints a service declares (e.g. public healthcare discovery). GET only;
                    // every other method on these paths still needs a valid token.
                    String[] open = java.util.Arrays.stream(publicGetPaths == null ? new String[0] : publicGetPaths)
                            .map(String::trim).filter(p -> !p.isEmpty()).toArray(String[]::new);
                    if (open.length > 0) {
                        auth.requestMatchers(HttpMethod.GET, open).permitAll();
                    }
                    auth.anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(JsonSecurityErrorWriter.entryPoint())
                        .accessDeniedHandler(JsonSecurityErrorWriter.accessDenied()))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(JsonSecurityErrorWriter.entryPoint())
                        .accessDeniedHandler(JsonSecurityErrorWriter.accessDenied()))
                .build();
    }

    /**
     * User tokens are RS256 (auth-service's private key, verified with its public keys); the shared secret only
     * verifies service tokens limited to {@code internal.service}. See {@link com.tattvamedha.moms.common.security.jwt.PlatformJwtDecoders}.
     */
    @Bean
    @ConditionalOnMissingBean
    JwtDecoder momsJwtDecoder(@Value("${moms.security.jwt-secret}") String secret,
                              @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer,
                              @Value("${moms.platform.security.audience:moms-platform}") String audience,
                              @Value("${moms.security.jwt.legacy-user-hs256:false}") boolean legacyUserHs256,
                              com.tattvamedha.moms.common.security.jwt.PlatformJwtKeys keys) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("moms.security.jwt-secret must be at least 32 bytes");
        }
        return com.tattvamedha.moms.common.security.jwt.PlatformJwtDecoders.create(keys, secret, issuer, audience, legacyUserHs256);
    }

    @Bean
    @ConditionalOnMissingBean
    JwtAuthenticationConverter momsJwtAuthenticationConverter(
            com.tattvamedha.moms.common.authz.EffectiveAuthoritiesConverter authorities) {
        // Effective permissions of the request's hospital, resolved by auth-service (not the token's claim).
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    @Bean
    @ConditionalOnMissingBean
    ServiceTokenIssuer serviceTokenIssuer(@Value("${moms.security.jwt-secret}") String secret,
                                          @Value("${spring.application.name}") String serviceName,
                                          @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer) {
        // Audiences required by every MOMS resource server, including the pre-existing services.
        return new ServiceTokenIssuer(secret, serviceName, issuer, List.of(
                "moms-platform", "hospital-service", "tenant-service", "notification-service",
                "department-service", "administration-service"));
    }

    // ------------------------------------------------------------------ service-to-service

    /**
     * Service-to-service client resolved through Eureka ({@code http://<service-name>/...}).
     *
     * <p>The load-balanced {@link RestClient} is built privately here instead of being exposed as a
     * {@code @LoadBalanced RestClient.Builder} bean. A load-balanced builder bean would replace Spring
     * Boot's default builder, and the Eureka client would then use it for its own registration calls,
     * treating {@code localhost} in {@code http://localhost:8761/eureka/} as a service name
     * ("No instances available for localhost") so the service never registers.</p>
     */
    @Bean
    @ConditionalOnMissingBean
    InternalServiceClient internalServiceClient(
            LoadBalancerClient loadBalancerClient,
            LoadBalancerRequestFactory loadBalancerRequestFactory,
            ServiceTokenIssuer tokens,
            @Value("${moms.platform.http.connect-timeout-ms:2000}") int connectTimeout,
            @Value("${moms.platform.http.read-timeout-ms:5000}") int readTimeout,
            @Value("${moms.platform.http.circuit.failure-threshold:5}") int failureThreshold,
            @Value("${moms.platform.http.circuit.open-seconds:10}") int openSeconds) {
        // java.net.http keeps a real connection pool (HTTP/1.1 keep-alive), unlike HttpURLConnection, which keeps
        // at most 5 idle connections per host and opens a new socket for every concurrent call beyond that.
        java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeout))
                .version(java.net.http.HttpClient.Version.HTTP_1_1)
                .build();
        var factory = new org.springframework.http.client.JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofMillis(readTimeout));
        RestClient loadBalanced = RestClient.builder()
                .requestFactory(factory)
                .requestInterceptor(new LoadBalancerInterceptor(loadBalancerClient, loadBalancerRequestFactory))
                .build();
        return new InternalServiceClient(loadBalanced, tokens,
                new com.tattvamedha.moms.common.client.ServiceCircuitBreakers(failureThreshold, Duration.ofSeconds(openSeconds)));
    }

    @Bean
    @ConditionalOnMissingBean
    com.tattvamedha.moms.common.files.FileReferenceClient fileReferenceClient(InternalServiceClient client) {
        return new com.tattvamedha.moms.common.files.FileReferenceClient(client);
    }

    @Bean
    @ConditionalOnMissingBean
    com.tattvamedha.moms.common.client.ReferenceDataClient referenceDataClient(InternalServiceClient client) {
        return new com.tattvamedha.moms.common.client.ReferenceDataClient(client);
    }

    @Bean
    @ConditionalOnMissingBean
    HospitalDirectory hospitalDirectory(InternalServiceClient client) {
        return new RemoteHospitalDirectory(client);
    }

    @Bean
    @ConditionalOnMissingBean
    ScopeResolver scopeResolver(HospitalDirectory directory) {
        return new ScopeResolver(directory);
    }

    // ------------------------------------------------------------------ safe permanent deletion

    /** Other services call this to ask whether a record they own is still referenced here. */
    @Bean
    @ConditionalOnMissingBean
    com.tattvamedha.moms.common.reference.InternalReferenceController internalReferenceController(
            JdbcTemplate jdbc, java.util.List<com.tattvamedha.moms.common.reference.ReferenceContributor> contributors) {
        return new com.tattvamedha.moms.common.reference.InternalReferenceController(jdbc, contributors);
    }

    @Bean
    @ConditionalOnMissingBean
    com.tattvamedha.moms.common.reference.ReferenceChecker referenceChecker(InternalServiceClient client) {
        return new com.tattvamedha.moms.common.reference.ReferenceChecker(client);
    }

    /** Quiet period: how long a record must stay inactive before it can be deleted (0 disables, e.g. in tests). */
    @Bean
    @ConditionalOnMissingBean
    com.tattvamedha.moms.common.persistence.DeletionGuard deletionGuard(
            com.tattvamedha.moms.common.reference.ReferenceChecker checker,
            @Value("${moms.platform.deletion.quiet-period-seconds:60}") long quietSeconds, JdbcTemplate jdbc) {
        return new com.tattvamedha.moms.common.persistence.DeletionGuard(checker, Duration.ofSeconds(Math.max(0, quietSeconds)), jdbc);
    }

    /** Patient-level authorization for MOMS Patient app endpoints (verified patient ↔ app-account links). */
    @Bean
    @ConditionalOnMissingBean
    com.tattvamedha.moms.common.selfservice.PatientSelfAccess patientSelfAccess(InternalServiceClient client) {
        return new com.tattvamedha.moms.common.selfservice.PatientSelfAccess(client);
    }

    /** Bounded growth for outbox, idempotency keys and tombstones (see PlatformRetentionJob). */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "moms.platform.retention", name = "enabled", havingValue = "true", matchIfMissing = true)
    com.tattvamedha.moms.common.persistence.PlatformRetentionJob platformRetentionJob(JdbcTemplate jdbc,
            @Value("${moms.platform.retention.outbox-days:14}") int outboxDays,
            @Value("${moms.platform.retention.processed-days:30}") int processedDays,
            @Value("${moms.platform.retention.batch:5000}") int batch,
            @Value("${moms.platform.retention.max-batches:40}") int maxBatches) {
        return new com.tattvamedha.moms.common.persistence.PlatformRetentionJob(jdbc, outboxDays, processedDays, batch, maxBatches);
    }

    /** Re-checks recently deleted records for late references (delayed consumers, in-flight writes). */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "moms.platform.deletion", name = "reconcile-enabled", havingValue = "true", matchIfMissing = true)
    com.tattvamedha.moms.common.persistence.DeletionReconciler deletionReconciler(
            JdbcTemplate jdbc, com.tattvamedha.moms.common.reference.ReferenceChecker checker) {
        return new com.tattvamedha.moms.common.persistence.DeletionReconciler(jdbc, checker);
    }

    // ------------------------------------------------------------------ persistence helpers

    @Bean
    @ConditionalOnMissingBean
    DocumentNumberService documentNumberService(JdbcTemplate jdbc) {
        return new DocumentNumberService(jdbc);
    }

    @Bean
    @ConditionalOnMissingBean
    OutboxService outboxService(JdbcTemplate jdbc, JsonMapper json) {
        return new OutboxService(jdbc, json);
    }

    @Bean
    @ConditionalOnMissingBean
    IdempotencyGuard idempotencyGuard(JdbcTemplate jdbc) {
        return new IdempotencyGuard(jdbc);
    }

    @Bean
    @ConditionalOnMissingBean
    com.tattvamedha.moms.common.outbox.ChargePublisher chargePublisher(OutboxService outbox) {
        return new com.tattvamedha.moms.common.outbox.ChargePublisher(outbox);
    }

    @Bean
    @ConditionalOnMissingBean
    com.tattvamedha.moms.common.outbox.NotificationPublisher notificationPublisher(OutboxService outbox) {
        return new com.tattvamedha.moms.common.outbox.NotificationPublisher(outbox);
    }

    @Bean
    @ConditionalOnMissingBean
    com.tattvamedha.moms.common.persistence.MasterDeletion masterDeletion(org.springframework.jdbc.core.JdbcTemplate jdbc,
            com.tattvamedha.moms.common.persistence.DeletionGuard guard, AuditPublisher audit) {
        return new com.tattvamedha.moms.common.persistence.MasterDeletion(jdbc, guard, audit);
    }

    @Bean
    @ConditionalOnMissingBean
    AuditPublisher auditPublisher(OutboxService outbox, @Value("${spring.application.name}") String serviceName) {
        return new AuditPublisher(outbox, serviceName);
    }

    @Bean
    @ConditionalOnProperty(prefix = "moms.platform.outbox", name = "relay-enabled", havingValue = "true", matchIfMissing = true)
    OutboxRelay outboxRelay(JdbcTemplate jdbc, InternalServiceClient client,
                            @Value("${moms.platform.outbox.max-attempts:10}") int maxAttempts,
                            @Value("${moms.platform.outbox.batch-size:25}") int batchSize) {
        return new OutboxRelay(jdbc, client, maxAttempts, batchSize);
    }
}
