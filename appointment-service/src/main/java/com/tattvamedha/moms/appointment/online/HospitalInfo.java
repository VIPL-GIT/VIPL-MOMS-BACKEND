package com.tattvamedha.moms.appointment.online;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/**
 * Hospital name and address for patient messages (from hospital-service), cached for a few minutes. Messages are never
 * held up by it: when hospital-service cannot answer, the message simply leaves the hospital line out.
 */
@Component
public class HospitalInfo {

    private static final Logger log = LoggerFactory.getLogger(HospitalInfo.class);
    private static final Duration TTL = Duration.ofMinutes(10);

    public record Info(String name, String address) {
    }

    private record Entry(Info info, Instant at) {
    }

    private final InternalServiceClient client;
    private final Map<UUID, Entry> cache = new ConcurrentHashMap<>();

    public HospitalInfo(InternalServiceClient client) {
        this.client = client;
    }

    public Optional<Info> of(UUID hospitalId) {
        Entry e = cache.get(hospitalId);
        if (e != null && e.at().plus(TTL).isAfter(Instant.now())) return Optional.ofNullable(e.info());
        try {
            Info info = client.getOptional("hospital-service", "/api/v1/internal/hospitals/" + hospitalId + "/document-header", null, hospitalId,
                    new ParameterizedTypeReference<Map<String, Object>>() { }).map(h -> new Info(text(h.get("hospitalName")),
                    join(text(h.get("addressLine1")), text(h.get("city"))))).orElse(null);
            cache.put(hospitalId, new Entry(info, Instant.now()));
            return Optional.ofNullable(info);
        } catch (RuntimeException ex) {
            log.warn("Hospital details for messages not available hospitalId={}: {}", hospitalId, ex.getMessage());
            return Optional.empty();
        }
    }

    private static String text(Object o) {
        return o == null || String.valueOf(o).isBlank() ? null : String.valueOf(o).trim();
    }

    private static String join(String a, String b) {
        if (a == null) return b;
        return b == null ? a : a + ", " + b;
    }
}
