package com.tattvamedha.moms.common.security.jwt;

import java.time.Duration;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.cloud.client.loadbalancer.LoadBalancerClient;
import org.springframework.cloud.client.loadbalancer.LoadBalancerInterceptor;
import org.springframework.cloud.client.loadbalancer.LoadBalancerRequestFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

/**
 * Public keys for verifying user tokens, for every servlet service (whether or not it uses the rest of the
 * platform conventions). auth-service defines its own {@link PlatformJwtKeys} from its signing key, so it never
 * calls itself.
 *
 * <ul>
 *   <li>{@code moms.security.jwt.public-jwks}: JWKS JSON (recommended in production, from configuration).</li>
 *   <li>{@code moms.security.jwt.jwks-uri}: where to fetch auth-service's keys (default through service discovery).</li>
 *   <li>{@code moms.security.jwt.legacy-user-hs256}: accept old HS256 user tokens (tests only; default false).</li>
 * </ul>
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = "com.nimbusds.jose.jwk.JWKSet")
public class PlatformJwtAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    PlatformJwtKeys platformJwtKeys(@Value("${moms.security.jwt.public-jwks:}") String staticJwks,
                                    @Value("${moms.security.jwt.jwks-uri:http://auth-service/.well-known/jwks.json}") String jwksUri,
                                    @Value("${moms.security.jwt.jwks-min-refresh:PT30S}") Duration minRefresh,
                                    ObjectProvider<LoadBalancerClient> loadBalancer,
                                    ObjectProvider<LoadBalancerRequestFactory> requests) {
        Supplier<String> fetcher = null;
        if (jwksUri != null && !jwksUri.isBlank()) {
            java.net.http.HttpClient http = java.net.http.HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(2)).version(java.net.http.HttpClient.Version.HTTP_1_1).build();
            var factory = new org.springframework.http.client.JdkClientHttpRequestFactory(http);
            factory.setReadTimeout(Duration.ofSeconds(3));
            RestClient.Builder builder = RestClient.builder().requestFactory(factory);
            LoadBalancerClient lb = loadBalancer.getIfAvailable();
            LoadBalancerRequestFactory rf = requests.getIfAvailable();
            boolean discovery = !jwksUri.contains("localhost") && !jwksUri.matches("https?://[0-9.]+(:\\d+)?/.*");
            if (lb != null && rf != null && discovery) {
                builder.requestInterceptor(new LoadBalancerInterceptor(lb, rf));
            }
            RestClient client = builder.build();
            fetcher = () -> client.get().uri(jwksUri).retrieve().body(String.class);
        }
        return new PlatformJwtKeys(staticJwks, fetcher, minRefresh);
    }
}
