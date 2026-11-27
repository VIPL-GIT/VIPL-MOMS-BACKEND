package com.tattvamedha.moms.auth.authz;

import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * Asks hospital-service which organisation owns a hospital. Ownership never changes, so answers are cached;
 * unknown hospitals are cached briefly to absorb repeated bad requests.
 */
public class RemoteHospitalTenantLookup implements HospitalTenantLookup {

    private static final Logger log = LoggerFactory.getLogger(RemoteHospitalTenantLookup.class);
    private static final Duration TTL = Duration.ofMinutes(30);
    private static final Duration NEGATIVE_TTL = Duration.ofSeconds(30);

    private record Cached(UUID tenantId, Instant until) {
    }

    private record HospitalScope(UUID hospitalId, UUID tenantId) {
    }

    private final RestClient restClient;
    private final ServiceTokenIssuer tokens;
    private final String baseUrl;
    private final Map<UUID, Cached> cache = new ConcurrentHashMap<>();

    public RemoteHospitalTenantLookup(RestClient restClient, ServiceTokenIssuer tokens, String baseUrl) {
        this.restClient = restClient;
        this.tokens = tokens;
        this.baseUrl = baseUrl;
    }

    @Override
    public Optional<UUID> tenantOf(UUID hospitalId) {
        Cached c = cache.get(hospitalId);
        if (c != null && Instant.now().isBefore(c.until())) {
            return Optional.ofNullable(c.tenantId());
        }
        try {
            HospitalScope scope = restClient.get()
                    .uri(baseUrl + "/api/v1/internal/hospitals/" + hospitalId + "/scope")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token())
                    .retrieve()
                    .body(HospitalScope.class);
            UUID tenant = scope == null ? null : scope.tenantId();
            cache.put(hospitalId, new Cached(tenant, Instant.now().plus(tenant == null ? NEGATIVE_TTL : TTL)));
            return Optional.ofNullable(tenant);
        } catch (HttpClientErrorException.NotFound ex) {
            cache.put(hospitalId, new Cached(null, Instant.now().plus(NEGATIVE_TTL)));
            return Optional.empty();
        } catch (RuntimeException ex) {
            log.warn("Hospital ownership lookup failed hospitalId={}: {}", hospitalId, ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
