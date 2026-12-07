package com.tattvamedha.moms.common.entitlement;

import com.tattvamedha.moms.common.authz.AuthzRedis;
import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Subscription entitlements (4 Dec 2026). Each service turns it on with {@code moms.entitlement.enabled=true} and
 * describes its paths:
 * <pre>
 * moms.entitlement.default-feature  feature of the whole service (for example LABORATORY), empty for none
 * moms.entitlement.category         CARE (default) or ADMIN
 * moms.entitlement.rules            /path/**=FEATURE:CATEGORY, ... (first match wins)
 * moms.entitlement.exempt           extra paths never checked
 * moms.entitlement.filter           false to keep only the EntitlementService bean (used by services that check
 *                                   entitlements in code)
 * </pre>
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "moms.entitlement", name = "enabled", havingValue = "true")
public class EntitlementAutoConfiguration {

    static final List<String> ALWAYS_EXEMPT = List.of("/actuator/**", "/internal/**", "/api/v1/internal/**", "/api/*/internal/**",
            "/api/v1/*/internal/**", "/api/v1/licensing/**", "/api/v1/auth/**", "/api/v1/profile/**", "/error");

    @Bean
    @ConditionalOnMissingBean
    EntitlementService entitlementService(ObjectProvider<LoadBalancerClient> loadBalancer, ObjectProvider<LoadBalancerRequestFactory> requests,
                                          ObjectProvider<AuthzRedis> redis,
                                          @Value("${moms.security.jwt-secret}") String secret,
                                          @Value("${moms.security.jwt-issuer:moms-auth-service}") String issuer,
                                          @Value("${spring.application.name:moms-service}") String serviceName,
                                          @Value("${moms.entitlement.local-ttl:PT30S}") Duration localTtl,
                                          @Value("${moms.entitlement.max-age:PT5M}") Duration maxAge,
                                          @Value("${moms.entitlement.stale-limit:PT30M}") Duration staleLimit) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        RestClient.Builder builder = RestClient.builder().requestFactory(factory);
        LoadBalancerClient lb = loadBalancer.getIfAvailable();
        LoadBalancerRequestFactory rf = requests.getIfAvailable();
        if (lb != null && rf != null) builder.requestInterceptor(new LoadBalancerInterceptor(lb, rf));
        return new EntitlementService(builder.build(),
                new ServiceTokenIssuer(secret, serviceName, issuer, List.of("moms-platform", "tenant-service")),
                redis.getIfAvailable(), localTtl, maxAge, staleLimit, Clock.systemUTC());
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnProperty(prefix = "moms.entitlement", name = "filter", havingValue = "true", matchIfMissing = true)
    FilterRegistrationBean<EntitlementFilter> entitlementFilter(EntitlementService service,
                                                                @Value("${moms.entitlement.rules:}") String[] rules,
                                                                @Value("${moms.entitlement.default-feature:}") String defaultFeature,
                                                                @Value("${moms.entitlement.category:CARE}") String category,
                                                                @Value("${moms.entitlement.exempt:}") String[] exempt) {
        List<String> exemptions = new java.util.ArrayList<>(ALWAYS_EXEMPT);
        Arrays.stream(exempt).map(String::trim).filter(s -> !s.isEmpty()).forEach(exemptions::add);
        FilterRegistrationBean<EntitlementFilter> bean = new FilterRegistrationBean<>(
                new EntitlementFilter(service, EntitlementRule.parse(rules), defaultFeature, category, exemptions));
        // After the Spring Security filter chain (order -100), so the signed-in user is known.
        bean.setOrder(0);
        bean.addUrlPatterns("/*");
        return bean;
    }
}
