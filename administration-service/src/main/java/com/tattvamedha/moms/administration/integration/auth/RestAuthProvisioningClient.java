package com.tattvamedha.moms.administration.integration.auth;

import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class RestAuthProvisioningClient implements AuthProvisioningClient {

    private final boolean enabled;
    private final String provisionPath;
    private final String suspendPath;
    private final String revokePath;
    private final String authoritiesPath;
    private final String identityPath;
    private final String displayNamePath;
    private final String serviceToken;
    private final RestClient client;

    public RestAuthProvisioningClient(
            @Value("${moms.services.auth.enabled:false}") boolean enabled,
            @Value("${moms.services.auth.base-url:http://localhost:8081}") String baseUrl,
            @Value("${moms.services.auth.staff-provision-path:/api/v1/admin/staff-access/provision}") String provisionPath,
            @Value("${moms.services.auth.staff-suspend-path:/api/v1/admin/staff-access/suspend}") String suspendPath,
            @Value("${moms.services.auth.staff-revoke-path:/api/v1/admin/staff-access/revoke}") String revokePath,
            @Value("${moms.services.auth.staff-authorities-path:/api/v1/admin/staff-access/staff/{staffId}/authorities}") String authoritiesPath,
            @Value("${moms.services.auth.staff-identity-path:/api/v1/admin/staff-access/staff/{staffId}/identity}") String identityPath,
            @Value("${moms.services.auth.staff-display-name-path:/api/v1/admin/staff-access/staff/{staffId}/display-name}") String displayNamePath,
            @Value("${moms.services.auth.service-token:}") String serviceToken
    ) {
        this.enabled = enabled;
        this.provisionPath = provisionPath;
        this.suspendPath = suspendPath;
        this.revokePath = revokePath;
        this.authoritiesPath = authoritiesPath;
        this.identityPath = identityPath;
        this.displayNamePath = displayNamePath;
        this.serviceToken = serviceToken == null ? "" : serviceToken.trim();
        this.client = RestClient.builder().baseUrl(baseUrl).build();
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public AuthStaffProvisioningResponse provision(AuthStaffProvisioningRequest request) {
        ensureEnabled();
        RestClient.RequestBodySpec spec = client.post().uri(provisionPath);
        applyServiceToken(spec);
        return spec.body(request).retrieve().body(AuthStaffProvisioningResponse.class);
    }

    @Override
    public void suspend(UUID staffId, UUID authUserId) {
        ensureEnabled();
        RestClient.RequestBodySpec spec = client.post().uri(suspendPath);
        applyServiceToken(spec);
        spec.body(new AccessStateRequest(staffId, authUserId)).retrieve().toBodilessEntity();
    }

    @Override
    public void revoke(UUID staffId, UUID authUserId) {
        ensureEnabled();
        RestClient.RequestBodySpec spec = client.post().uri(revokePath);
        applyServiceToken(spec);
        spec.body(new AccessStateRequest(staffId, authUserId)).retrieve().toBodilessEntity();
    }


    @Override
    public void replaceAuthorities(UUID staffId, List<String> authorities) {
        ensureEnabled();
        RestClient.RequestBodySpec spec = client.put().uri(authoritiesPath, staffId);
        applyServiceToken(spec);
        spec.body(new ReplaceAuthoritiesRequest(authorities == null ? List.of() : List.copyOf(authorities)))
                .retrieve().toBodilessEntity();
    }


    @Override
    public AuthStaffIdentityResponse staffIdentity(UUID staffId) {
        ensureEnabled();
        RestClient.RequestHeadersSpec<?> spec = client.get().uri(identityPath, staffId);
        if (serviceToken.isBlank()) throw new IllegalStateException("Auth Service internal token is not configured");
        return spec.header("X-Internal-Service-Token", serviceToken).retrieve().body(AuthStaffIdentityResponse.class);
    }

    @Override
    public void updateDisplayName(UUID staffId, String displayName) {
        ensureEnabled();
        RestClient.RequestBodySpec spec = client.put().uri(displayNamePath, staffId);
        applyServiceToken(spec);
        spec.body(new UpdateDisplayNameRequest(displayName)).retrieve().toBodilessEntity();
    }

    private void applyServiceToken(RestClient.RequestBodySpec spec) {
        if (serviceToken.isBlank()) {
            throw new IllegalStateException(
                    "Auth Service internal token is not configured");
        }
        spec.header("X-Internal-Service-Token", serviceToken);
    }

    private void ensureEnabled() {
        if (!enabled) throw new IllegalStateException("Auth staff provisioning integration is disabled");
    }

    private record AccessStateRequest(UUID staffId, UUID authUserId) {}
    private record ReplaceAuthoritiesRequest(List<String> authorities) {}
    private record UpdateDisplayNameRequest(String displayName) {}
}
