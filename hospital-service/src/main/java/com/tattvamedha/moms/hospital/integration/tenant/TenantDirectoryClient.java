package com.tattvamedha.moms.hospital.integration.tenant;

import com.tattvamedha.moms.hospital.exception.InvalidRequestException;
import java.util.UUID;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;

/**
 * Validates the owning tenant before a hospital branch is created.
 *
 * <p>The caller's bearer token is forwarded. Auth Service issues access tokens
 * with both hospital-service and tenant-service audiences, so the Tenant
 * Service performs its own permission and organization-scope checks.
 */
@Component
public class TenantDirectoryClient {
    private static final Logger log = LoggerFactory.getLogger(TenantDirectoryClient.class);
    private final RestClient client;
    private final boolean enabled;

    public TenantDirectoryClient(
            RestClient.Builder builder,
            @Value("${moms.services.tenant.base-url:http://localhost:8082}") String baseUrl,
            @Value("${moms.services.tenant.enabled:true}") boolean enabled) {
        this.client = builder.baseUrl(baseUrl).build();
        this.enabled = enabled;
    }

    public void assertTenantAccessible(UUID tenantId, String authorizationHeader) {
        if (!enabled) {
            log.warn("Tenant-service validation is disabled tenantId={}", tenantId);
            return;
        }
        if (authorizationHeader == null || authorizationHeader.isBlank()) {
            throw new InvalidRequestException("Authorization header is required for tenant validation");
        }
        try {
            client.get()
                    .uri("/api/v1/tenants/{tenantId}", tenantId)
                    .header(HttpHeaders.AUTHORIZATION, authorizationHeader)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.NotFound ex) {
            throw new InvalidRequestException("Tenant does not exist");
        } catch (HttpClientErrorException.Forbidden ex) {
            throw new InvalidRequestException("Tenant is outside your authorized scope");
        } catch (RestClientResponseException ex) {
            throw new InvalidRequestException(
                    "Tenant validation failed with status " + ex.getStatusCode().value());
        } catch (RestClientException ex) {
            log.error("Tenant Service validation unavailable tenantId={}", tenantId, ex);
            throw new InvalidRequestException("Tenant Service is unavailable");
        }
    }
}
