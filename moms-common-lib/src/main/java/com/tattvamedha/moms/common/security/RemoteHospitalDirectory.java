package com.tattvamedha.moms.common.security;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.core.ParameterizedTypeReference;

/**
 * Looks up hospital ownership from hospital-service's internal scope endpoint, caching positive answers briefly.
 * Hospital-to-tenant ownership is immutable in hospital-service, so a short cache is safe.
 */
public class RemoteHospitalDirectory implements HospitalDirectory {

    private static final Duration TTL = Duration.ofMinutes(10);

    private final InternalServiceClient client;
    private final Map<UUID, Cached> cache = new ConcurrentHashMap<>();

    public RemoteHospitalDirectory(InternalServiceClient client) {
        this.client = client;
    }

    @Override
    public Optional<UUID> tenantOf(UUID hospitalId) {
        Cached c = cache.get(hospitalId);
        if (c != null && Instant.now().isBefore(c.until())) {
            return Optional.of(c.tenantId());
        }
        Optional<HospitalScope> scope = client.getOptional("hospital-service",
                "/api/v1/internal/hospitals/" + hospitalId + "/scope", null, null,
                new ParameterizedTypeReference<HospitalScope>() { });
        scope.ifPresent(s -> cache.put(hospitalId, new Cached(s.tenantId(), Instant.now().plus(TTL))));
        return scope.map(HospitalScope::tenantId);
    }

    public record HospitalScope(UUID hospitalId, UUID tenantId, String hospitalCode, String hospitalName, String status) {
    }

    private record Cached(UUID tenantId, Instant until) {
    }
}
