package com.tattvamedha.moms.common.reference;

import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.ExternalServiceException;
import com.tattvamedha.moms.common.exception.MomsException;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;

/**
 * Asks other services whether a record is still referenced. Fails closed: if a service cannot answer
 * (down, timeout, unknown type), an {@link ExternalServiceException} (503) is thrown and nothing is deleted.
 */
public class ReferenceChecker implements ReferenceCounter {

    private static final Logger log = LoggerFactory.getLogger(ReferenceChecker.class);
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() { };

    private final InternalServiceClient client;

    public ReferenceChecker(InternalServiceClient client) {
        this.client = client;
    }

    /** A service and reference type to consult, with a human label used in the "in use" message. */
    public record Remote(String service, String type, String usedFor) {
    }

    @Override
    public long count(Remote remote, UUID id, UUID tenantId, UUID hospitalId) {
        long started = System.nanoTime();
        try {
            Map<String, Object> body = client.getOptional(remote.service(), "/internal/references/" + remote.type() + "/" + id,
                    tenantId, hospitalId, MAP).orElseThrow(() -> new IllegalStateException("reference type not supported"));
            Object data = body.get("data");
            Object value = (data instanceof Map<?, ?> m ? m : body).get("references");
            if (!(value instanceof Number n)) {
                throw new IllegalStateException("reference count missing");
            }
            log.debug("Reference check service={} type={} references={} tookMs={}", remote.service(), remote.type(), n,
                    (System.nanoTime() - started) / 1_000_000);
            return n.longValue();
        } catch (MomsException | IllegalStateException ex) {
            log.error("Reference check failed service={} type={} cause={}", remote.service(), remote.type(), ex.getClass().getSimpleName());
            throw new ExternalServiceException(friendly(remote.service())
                    + " could not confirm that this record is unused, so it was not deleted. Please try again shortly.");
        }
    }

    private static String friendly(String service) {
        String name = service.replace("-service", "").replace('-', ' ');
        return Character.toUpperCase(name.charAt(0)) + name.substring(1) + " service";
    }
}
