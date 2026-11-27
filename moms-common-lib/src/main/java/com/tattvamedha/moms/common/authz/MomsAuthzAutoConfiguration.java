package com.tattvamedha.moms.common.authz;

import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

/**
 * Dynamic permission enforcement for every MOMS resource server (platform and standalone services alike).
 *
 * <pre>
 * moms.authz.source           remote (default) | token (automated tests only)
 * moms.authz.local-ttl        how long a set is trusted without Redis (default 10s)
 * moms.authz.max-age          upper bound even when Redis confirms the stamp (default 60s)
 * moms.authz.stale-fallback   how long a set may be used while auth-service is unreachable (default 5m)
 * moms.authz.redis.enabled    use the shared Redis cache and revision keys (default true)
 * moms.authz.high-risk-permissions  patterns never granted from an unverified set (default HighRiskPermissions.DEFAULTS)
 * moms.authz.redis.host/port/password/database
 * </pre>
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "moms.security", name = "jwt-secret")
public class MomsAuthzAutoConfiguration {

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    @ConditionalOnExpression("'${moms.authz.source:remote}' != 'token' and ${moms.authz.redis.enabled:true}")
    AuthzRedis authzRedis(@Value("${moms.authz.redis.host:${REDIS_HOST:localhost}}") String host,
                          @Value("${moms.authz.redis.port:${REDIS_PORT:6379}}") int port,
                          @Value("${moms.authz.redis.password:${REDIS_PASSWORD:}}") String password,
                          @Value("${moms.authz.redis.database:0}") int database,
                          @Value("${moms.authz.redis.timeout:250ms}") Duration timeout,
                          @Value("${moms.authz.redis.access-ttl:1h}") Duration accessTtl,
                          @Value("${moms.authz.redis.cool-down:30s}") Duration coolDown) {
        return new AuthzRedis(host, port, password, database, timeout, accessTtl, coolDown);
    }

    @Bean
    @ConditionalOnMissingBean(EffectiveAccessLoader.class)
    @ConditionalOnExpression("'${moms.authz.source:remote}' != 'token'")
    EffectiveAccessLoader remoteEffectiveAccessLoader(
            LoadBalancerClient loadBalancerClient,
            LoadBalancerRequestFactory loadBalancerRequestFactory,
            ObjectProvider<ServiceTokenIssuer> issuer,
            @Value("${moms.security.jwt-secret}") String secret,
            @Value("${spring.application.name}") String serviceName,
            @Value("${moms.security.jwt-issuer:moms-auth-service}") String tokenIssuer,
            @Value("${moms.authz.auth-service-url:http://auth-service}") String baseUrl,
            @Value("${moms.authz.connect-timeout:2s}") Duration connectTimeout,
            @Value("${moms.authz.read-timeout:3s}") Duration readTimeout) {
        java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .version(java.net.http.HttpClient.Version.HTTP_1_1)
                .build();
        var factory = new org.springframework.http.client.JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(readTimeout);
        RestClient.Builder builder = RestClient.builder().requestFactory(factory);
        if (baseUrl.startsWith("http://auth-service") || baseUrl.startsWith("lb://")) {
            builder.requestInterceptor(new LoadBalancerInterceptor(loadBalancerClient, loadBalancerRequestFactory));
        }
        ServiceTokenIssuer tokens = issuer.getIfAvailable(() -> new ServiceTokenIssuer(secret, serviceName, tokenIssuer,
                List.of("moms-platform", "auth-service", "hospital-service", "tenant-service", "notification-service",
                        "department-service", "administration-service")));
        return new RemoteEffectiveAccessLoader(builder.build(), tokens, baseUrl.replace("lb://", "http://"));
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnExpression("'${moms.authz.source:remote}' != 'token'")
    EffectiveAccessCache effectiveAccessCache(EffectiveAccessLoader loader, ObjectProvider<AuthzRedis> redis,
                                              @Value("${moms.authz.local-ttl:10s}") Duration localTtl,
                                              @Value("${moms.authz.max-age:60s}") Duration maxAge,
                                              @Value("${moms.authz.stale-fallback:5m}") Duration staleFallback,
                                              @Value("${moms.authz.max-entries:50000}") int maxEntries) {
        return new EffectiveAccessCache(loader, redis.getIfAvailable(), localTtl, maxAge, staleFallback, maxEntries);
    }

    @Bean
    @ConditionalOnMissingBean
    EffectiveAuthoritiesConverter effectiveAuthoritiesConverter(ObjectProvider<EffectiveAccessCache> cache,
            @Value("${moms.authz.high-risk-permissions:}") List<String> highRisk) {
        // Configured patterns replace the defaults; leave empty to use HighRiskPermissions.DEFAULTS.
        List<String> patterns = highRisk == null || highRisk.stream().allMatch(String::isBlank)
                ? HighRiskPermissions.DEFAULTS : highRisk;
        return new EffectiveAuthoritiesConverter(cache.getIfAvailable(), new HighRiskPermissions(patterns));
    }

    @Bean(name = "permissionGuard")
    @ConditionalOnMissingBean(name = "permissionGuard")
    PermissionGuard permissionGuard(ObjectProvider<EffectiveAccessCache> cache) {
        return new PermissionGuard(cache.getIfAvailable());
    }
}
