package com.tattvamedha.moms.common.authz;

import com.tattvamedha.moms.common.security.ServiceTokenIssuer;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;

/** Asks auth-service ({@code GET /internal/authz/effective}) for a user's effective access. */
public class RemoteEffectiveAccessLoader implements EffectiveAccessLoader {

    private final RestClient restClient;
    private final ServiceTokenIssuer tokens;
    private final String baseUrl;

    public RemoteEffectiveAccessLoader(RestClient restClient, ServiceTokenIssuer tokens, String baseUrl) {
        this.restClient = restClient;
        this.tokens = tokens;
        this.baseUrl = baseUrl;
    }

    @Override
    public EffectiveAccess load(UUID userId, UUID requestedHospitalId) {
        String uri = baseUrl + "/internal/authz/effective?userId=" + userId
                + (requestedHospitalId == null ? "" : "&hospitalId=" + requestedHospitalId);
        EffectiveAccess access = restClient.get()
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token())
                .retrieve()
                .body(EffectiveAccess.class);
        if (access == null) {
            throw new IllegalStateException("Empty answer from auth-service");
        }
        return access;
    }
}
