package com.tattvamedha.moms.common.selfservice;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.MomsException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Patient-level authorization for MOMS Patient app endpoints ({@code /me/...}). The signed-in app account may see a
 * patient's records only if healthcare-consumer-service holds an ACTIVE verified link between the two
 * ({@code GET /internal/app-accounts/{userId}/patients}). Links are cached per account for {@link #TTL}, so an unlink
 * takes effect within that time.
 *
 * <p>A patient that is not linked is answered with 404, not 403: the app cannot learn whether a patient ID exists.
 */
public class PatientSelfAccess {

    public static final Duration TTL = Duration.ofSeconds(15);

    public record Link(UUID patientId, UUID tenantId) {
    }

    private record Cached(List<Link> links, Instant at) {
    }

    private final InternalServiceClient client;
    private final Clock clock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public PatientSelfAccess(InternalServiceClient client) {
        this(client, Clock.systemUTC());
    }

    public PatientSelfAccess(InternalServiceClient client, Clock clock) {
        this.client = client;
        this.clock = clock;
    }

    /** The signed-in app account (JWT subject). */
    public UUID currentUser() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        try {
            return UUID.fromString(auth.getName());
        } catch (RuntimeException e) {
            throw new MomsException(HttpStatus.FORBIDDEN, "APP_ACCOUNT_REQUIRED", "Sign in to the MOMS Patient app first.");
        }
    }

    /**
     * WEB for the patient web portal ("Swastya Web"), APP for the Swastya app. An organisation whose subscription does not
     * include that channel does not show its records there (healthcare-consumer-service filters).
     */
    public static String channel() {
        if (org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()
                instanceof org.springframework.web.context.request.ServletRequestAttributes a) {
            String h = a.getRequest().getHeader("X-Client-Application");
            if (h != null && h.trim().equalsIgnoreCase("swastya web")) return "WEB";
        }
        return "APP";
    }

    public List<Link> links() {
        UUID user = currentUser();
        String channel = channel();
        String key = user + ":" + channel;
        Cached c = cache.get(key);
        if (c != null && c.at().plus(TTL).isAfter(clock.instant())) {
            return c.links();
        }
        Map<String, List<Map<String, String>>> body = client.getOptional("healthcare-consumer-service",
                "/internal/app-accounts/" + user + "/patients?channel=" + channel, null, null,
                new ParameterizedTypeReference<Map<String, List<Map<String, String>>>>() { }).orElse(Map.of());
        List<Link> links = body.getOrDefault("patients", List.of()).stream()
                .map(m -> new Link(UUID.fromString(m.get("patientId")), UUID.fromString(m.get("tenantId")))).toList();
        if (cache.size() > 10_000) {
            cache.clear(); // bounded memory; entries are cheap to rebuild
        }
        cache.put(key, new Cached(links, clock.instant()));
        return links;
    }

    /** The link for {@code patientId}, or 404 when this account is not linked to it. */
    public Link require(UUID patientId) {
        return links().stream().filter(l -> l.patientId().equals(patientId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PATIENT_NOT_FOUND",
                        "This patient is not linked to your app. Link your hospital record first."));
    }

    /** {@code patientId} when given (and linked); otherwise every linked patient. */
    public List<Link> select(UUID patientId) {
        return patientId == null ? links() : List.of(require(patientId));
    }
}
