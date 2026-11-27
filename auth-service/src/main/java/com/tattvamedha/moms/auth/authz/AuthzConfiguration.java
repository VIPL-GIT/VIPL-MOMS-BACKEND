package com.tattvamedha.moms.auth.authz;

import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class AuthzConfiguration {

    /**
     * auth-service resolves its own requests straight from PostgreSQL (the resolver keeps an in-memory copy keyed
     * by revision), so a change made here is visible to the very next request without waiting for Redis.
     */
    @Bean
    com.tattvamedha.moms.common.authz.EffectiveAccessCache effectiveAccessCache(EffectivePermissionResolver resolver,
            @Value("${moms.authz.stale-fallback:5m}") Duration staleFallback) {
        return new com.tattvamedha.moms.common.authz.EffectiveAccessCache(resolver, null, Duration.ZERO, Duration.ZERO,
                staleFallback, 10_000);
    }

    @Bean
    @ConditionalOnMissingBean(HospitalTenantLookup.class)
    HospitalTenantLookup hospitalTenantLookup(LoadBalancerClient loadBalancerClient,
                                              LoadBalancerRequestFactory loadBalancerRequestFactory,
                                              @Value("${moms.security.jwt-secret}") String secret,
                                              @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer,
                                              @Value("${moms.authz.hospital-service-url:http://hospital-service}") String baseUrl) {
        var http = java.net.http.HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
                .version(java.net.http.HttpClient.Version.HTTP_1_1).build();
        var factory = new org.springframework.http.client.JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
        RestClient.Builder builder = RestClient.builder().requestFactory(factory);
        if (baseUrl.startsWith("http://hospital-service")) {
            builder.requestInterceptor(new LoadBalancerInterceptor(loadBalancerClient, loadBalancerRequestFactory));
        }
        ServiceTokenIssuer tokens = new ServiceTokenIssuer(secret, "auth-service", issuer,
                List.of("moms-platform", "hospital-service"));
        return new RemoteHospitalTenantLookup(builder.build(), tokens, baseUrl);
    }
}
