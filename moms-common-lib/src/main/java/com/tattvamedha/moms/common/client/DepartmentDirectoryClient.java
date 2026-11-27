package com.tattvamedha.moms.common.client;

import com.tattvamedha.moms.common.client.ReferenceDataClient.DepartmentRef;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Department lookup for services that do not run the MOMS platform auto-configuration (hospital-service,
 * administration-service). Same contract as {@link ReferenceDataClient#activeDepartment}: department-service
 * {@code GET /internal/departments/{id}} with a service token. The caller maps the outcome to its own exceptions.
 */
public class DepartmentDirectoryClient {

    private static final Logger log = LoggerFactory.getLogger(DepartmentDirectoryClient.class);

    /** Thrown when department-service cannot answer; callers must refuse the write (fail closed). */
    public static class DirectoryUnavailableException extends RuntimeException {
        public DirectoryUnavailableException(String message) {
            super(message);
        }
    }

    private final RestClient client;
    private final ServiceTokenIssuer tokens;

    /** {@code client} must be load-balanced (it calls {@code http://department-service}). */
    public DepartmentDirectoryClient(RestClient client, ServiceTokenIssuer tokens) {
        this.client = client;
        this.tokens = tokens;
    }

    public Optional<DepartmentRef> find(UUID departmentId, UUID tenantId, UUID hospitalId) {
        long started = System.nanoTime();
        try {
            DepartmentRef ref = client.get()
                    .uri("http://department-service/internal/departments/" + departmentId)
                    .headers(h -> {
                        h.setBearerAuth(tokens.token());
                        if (tenantId != null) h.set(ScopeResolver.TENANT_HEADER, tenantId.toString());
                        if (hospitalId != null) h.set(ScopeResolver.HOSPITAL_HEADER, hospitalId.toString());
                        String correlationId = MDC.get("correlationId");
                        if (correlationId != null) h.set("X-Correlation-ID", correlationId);
                    })
                    .retrieve()
                    .body(DepartmentRef.class);
            log.debug("Department lookup id={} found={} tookMs={}", departmentId, ref != null, (System.nanoTime() - started) / 1_000_000);
            return Optional.ofNullable(ref);
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                return Optional.empty();
            }
            log.error("Department lookup refused id={} status={}", departmentId, ex.getStatusCode().value());
            throw new DirectoryUnavailableException("Department service refused the lookup.");
        } catch (RestClientException ex) {
            log.error("Department lookup failed id={} cause={}", departmentId, ex.getClass().getSimpleName());
            throw new DirectoryUnavailableException("Department service is not reachable.");
        }
    }
}
