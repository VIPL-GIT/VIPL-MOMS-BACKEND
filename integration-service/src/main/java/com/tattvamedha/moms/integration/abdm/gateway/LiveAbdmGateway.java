package com.tattvamedha.moms.integration.abdm.gateway;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * ABDM sandbox / production gateway (V3 APIs).
 *
 * <p>Status, stated plainly: only the gateway session call ({@code POST /api/hiecm/gateway/v3/sessions}) is built,
 * so that an administrator can check issued credentials from the settings page. Verification, care-context
 * linking, consent and data transfer against the real gateway also need request encryption with ABDM's public key,
 * a public callback (bridge) URL, gateway-token checking on callbacks and Fidelius (ECDH) payload encryption; they
 * are refused here with NOT_IMPLEMENTED until they can be built and tested against the sandbox with issued
 * credentials. Nothing in this class is certified.
 *
 * <p>Credentials come from the environment only ({@code ABDM_CLIENT_ID}, {@code ABDM_CLIENT_SECRET}); they are never
 * stored, logged or returned.
 */
public class LiveAbdmGateway implements AbdmGateway {

    private static final Logger log = LoggerFactory.getLogger(LiveAbdmGateway.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String environment;
    private final String gatewayUrl;
    private final String clientId;
    private final String clientSecret;
    private final HttpClient http;

    public LiveAbdmGateway(String environment, String gatewayUrl, String clientId, String clientSecret) {
        this.environment = environment;
        this.gatewayUrl = gatewayUrl == null ? "" : gatewayUrl.trim().replaceAll("/+$", "");
        this.clientId = clientId == null ? "" : clientId.trim();
        this.clientSecret = clientSecret == null ? "" : clientSecret;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    @Override
    public String environment() {
        return environment;
    }

    private String cmId() {
        return "PRODUCTION".equals(environment) ? "abdm" : "sbx";
    }

    @Override
    public Readiness readiness() {
        if (gatewayUrl.isEmpty()) {
            return new Readiness("NOT_CONFIGURED", "PRODUCTION".equals(environment)
                    ? "The production gateway URL is not configured (ABDM_PRODUCTION_GATEWAY_URL). It is issued with production access."
                    : "The sandbox gateway URL is not configured (ABDM_SANDBOX_GATEWAY_URL).");
        }
        if (clientId.isEmpty() || clientSecret.isEmpty()) {
            return new Readiness("AWAITING_CREDENTIALS", "No ABDM client credentials are set. Ask ABDM for "
                    + ("PRODUCTION".equals(environment) ? "production" : "sandbox")
                    + " credentials and set ABDM_CLIENT_ID and ABDM_CLIENT_SECRET on the integration service.");
        }
        return new Readiness("NOT_IMPLEMENTED", "Credentials are set. Only the connection test is available: ABHA verification, "
                + "Scan & Share, care-context linking and consent against the real gateway are not built yet and need sandbox testing.");
    }

    @Override
    public Readiness testConnection() {
        Readiness r = readiness();
        if (!"NOT_IMPLEMENTED".equals(r.state())) {
            return r;
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("clientId", clientId);
            body.put("clientSecret", clientSecret);
            body.put("grantType", "client_credentials");
            HttpRequest request = HttpRequest.newBuilder(URI.create(gatewayUrl + "/api/hiecm/gateway/v3/sessions"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .header("REQUEST-ID", UUID.randomUUID().toString())
                    .header("TIMESTAMP", Instant.now().truncatedTo(ChronoUnit.MILLIS).toString())
                    .header("X-CM-ID", cmId())
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 == 2) {
                JsonNode json = JSON.readTree(response.body());
                boolean token = json.has("accessToken") && !json.get("accessToken").asString("").isBlank();
                return token ? new Readiness("CONNECTED", "The " + environment.toLowerCase() + " gateway issued a session token. "
                        + "Other ABDM operations are not built yet.")
                        : new Readiness("ERROR", "The gateway answered without a session token.");
            }
            log.warn("ABDM session test failed environment={} status={}", environment, response.statusCode());
            return new Readiness("ERROR", "The gateway refused the credentials (HTTP " + response.statusCode() + ").");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Readiness("ERROR", "The connection test was interrupted.");
        } catch (Exception e) {
            log.warn("ABDM session test could not reach the gateway environment={} error={}", environment, e.getClass().getSimpleName());
            return new Readiness("ERROR", "The gateway could not be reached from the integration service.");
        }
    }

    private AbdmUnavailableException notBuilt(String what) {
        Readiness r = readiness();
        if (!"NOT_IMPLEMENTED".equals(r.state())) {
            return new AbdmUnavailableException(r.state(), r.message());
        }
        return new AbdmUnavailableException("NOT_IMPLEMENTED", what + " against the ABDM " + environment.toLowerCase()
                + " gateway is not built yet. Use mock mode for training, or complete sandbox integration first.");
    }

    @Override
    public OtpChallenge requestOtp(String method, String identifier) {
        throw notBuilt("ABHA verification");
    }

    @Override
    public VerifiedProfile verifyOtp(String method, String transactionRef, String otp) {
        throw notBuilt("ABHA verification");
    }

    @Override
    public LinkResult linkCareContexts(String hipId, String abhaAddress, String patientReference, List<CareContextRef> contexts) {
        throw notBuilt("Care-context linking");
    }

    @Override
    public ConsentResult requestConsent(String hiuId, String abhaAddress, ConsentDraft draft) {
        throw notBuilt("Consent requests");
    }

    @Override
    public List<FetchedRecord> fetchHealthInformation(String hiuId, String artefactRef, String abhaAddress, List<String> hiTypes,
                                                      LocalDate from, LocalDate to) {
        throw notBuilt("Health-information requests");
    }
}
