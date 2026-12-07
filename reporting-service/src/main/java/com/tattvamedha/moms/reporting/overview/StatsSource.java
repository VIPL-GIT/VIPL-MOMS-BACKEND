package com.tattvamedha.moms.reporting.overview;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/**
 * Hospital-wide counts from each owning service's internal statistics endpoint (one SQL aggregate per figure, no
 * patient data). Called with the service token for a hospital whose scope was already validated for the caller.
 *
 * <p>Counts are cached per tenant + hospital + source + date for {@code fresh-ttl} (30 s by default). They hold no
 * personal data and the cache key carries the full scope, so one hospital's figures can never be served for
 * another. Whether a caller may see a source is decided before the cache is read. When a source fails, the last
 * figures younger than {@code stale-limit} are returned marked stale with their time; otherwise nothing.</p>
 */
@Component
public class StatsSource {

    private static final ParameterizedTypeReference<ApiResponse<Map<String, Object>>> TYPE = new ParameterizedTypeReference<>() { };
    private static final int MAX_ENTRIES = 5000;

    public enum Source {
        OPD("appointment-service", "/api/v1/appointments/internal/stats"),
        IPD("admission-service", "/api/v1/admissions/internal/stats"),
        CLINICAL("treatment-service", "/api/v1/treatments/internal/stats"),
        LABORATORY("laboratory-service", "/api/v1/laboratory/internal/stats"),
        RADIOLOGY("radiology-service", "/api/v1/radiology/internal/stats"),
        PHARMACY("pharmacy-service", "/api/v1/pharmacy/internal/stats"),
        FINANCE("billing-service", "/api/v1/billing/internal/stats"),
        PATIENTS("healthcare-consumer-service", "/api/v1/healthcare-consumers/internal/stats");

        final String service;
        final String path;

        Source(String service, String path) {
            this.service = service;
            this.path = path;
        }
    }

    /** Figures and, when they are not current, the time they were read. */
    public record Stats(Map<String, Object> values, Instant asOf, boolean stale) {
    }

    private record Key(UUID tenantId, UUID hospitalId, Source source, LocalDate date) {
    }

    private record Entry(Map<String, Object> values, Instant at) {
    }

    private final InternalServiceClient client;
    private final Duration freshTtl;
    private final Duration staleLimit;
    private final Map<Key, Entry> cache = new ConcurrentHashMap<>();
    private Clock clock = Clock.systemUTC();

    @Autowired
    public StatsSource(InternalServiceClient client,
                       @Value("${moms.dashboard.stats.fresh-ttl:PT30S}") Duration freshTtl,
                       @Value("${moms.dashboard.stats.stale-limit:PT10M}") Duration staleLimit) {
        this.client = client;
        this.freshTtl = freshTtl;
        this.staleLimit = staleLimit;
    }

    void clock(Clock clock) {
        this.clock = clock;
    }

    /**
     * Figures of {@code source} for one hospital and day.
     *
     * @throws DelegatedClient.SourceException when the source cannot answer and nothing recent is cached
     */
    public Stats get(UUID tenantId, UUID hospitalId, Source source, LocalDate date, AtomicInteger calls) {
        Key key = new Key(tenantId, hospitalId, source, date);
        Instant now = clock.instant();
        Entry hit = cache.get(key);
        if (hit != null && hit.at().plus(freshTtl).isAfter(now)) {
            return new Stats(hit.values(), null, false);
        }
        try {
            calls.incrementAndGet();
            Optional<ApiResponse<Map<String, Object>>> r = client.getOptional(source.service, source.path + "?date=" + date,
                    tenantId, hospitalId, TYPE);
            Map<String, Object> values = r.map(ApiResponse::data).orElse(null);
            if (values == null) {
                throw new DelegatedClient.SourceException(404, "Statistics not offered by " + source.service);
            }
            if (cache.size() >= MAX_ENTRIES) {
                cache.clear();
            }
            cache.put(key, new Entry(Map.copyOf(withoutNulls(values)), now));
            return new Stats(values, null, false);
        } catch (DelegatedClient.SourceException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            if (hit != null && hit.at().plus(staleLimit).isAfter(now)) {
                return new Stats(hit.values(), hit.at(), true);
            }
            throw new DelegatedClient.SourceException(0, "Source temporarily unavailable");
        }
    }

    private static Map<String, Object> withoutNulls(Map<String, Object> in) {
        Map<String, Object> out = new java.util.HashMap<>();
        in.forEach((k, v) -> {
            if (k != null && v != null) {
                out.put(k, v);
            }
        });
        return out;
    }

    /** For tests and diagnostics. */
    int size() {
        return cache.size();
    }
}
