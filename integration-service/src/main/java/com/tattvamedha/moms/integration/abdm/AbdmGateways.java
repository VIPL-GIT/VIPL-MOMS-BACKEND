package com.tattvamedha.moms.integration.abdm;

import com.tattvamedha.moms.integration.abdm.gateway.AbdmGateway;
import com.tattvamedha.moms.integration.abdm.gateway.LiveAbdmGateway;
import com.tattvamedha.moms.integration.abdm.gateway.MockAbdmGateway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Chooses the gateway for a hospital's configured environment. Credentials and URLs come from the environment of
 * the integration service only; the database and the browser never see them.
 */
@Component
public class AbdmGateways {

    private final MockAbdmGateway mock = new MockAbdmGateway();
    private final LiveAbdmGateway sandbox;
    private final LiveAbdmGateway production;
    private final boolean credentials;

    public AbdmGateways(@Value("${moms.abdm.sandbox.gateway-url:}") String sandboxUrl,
                        @Value("${moms.abdm.production.gateway-url:}") String productionUrl,
                        @Value("${moms.abdm.client-id:}") String clientId,
                        @Value("${moms.abdm.client-secret:}") String clientSecret) {
        this.sandbox = new LiveAbdmGateway("SANDBOX", sandboxUrl, clientId, clientSecret);
        this.production = new LiveAbdmGateway("PRODUCTION", productionUrl, clientId, clientSecret);
        this.credentials = clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
    }

    /** Whether ABDM client credentials are present in the environment (never their values). */
    public boolean credentialsConfigured() {
        return credentials;
    }

    /** Null for DISABLED. */
    public AbdmGateway forEnvironment(String environment) {
        return switch (environment == null ? "DISABLED" : environment) {
            case "MOCK" -> mock;
            case "SANDBOX" -> sandbox;
            case "PRODUCTION" -> production;
            default -> null;
        };
    }
}
