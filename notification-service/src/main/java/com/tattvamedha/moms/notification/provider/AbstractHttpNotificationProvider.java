package com.tattvamedha.moms.notification.provider;

import com.tattvamedha.moms.notification.config.NotificationProperties;
import com.tattvamedha.moms.notification.entity.enums.NotificationChannel;
import com.tattvamedha.moms.notification.exception.ProviderUnavailableException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

public abstract class AbstractHttpNotificationProvider implements NotificationProvider {
    private final Logger log = LoggerFactory.getLogger(getClass());
    private final RestClient.Builder restClientBuilder;
    private final NotificationProperties properties;

    protected AbstractHttpNotificationProvider(RestClient.Builder restClientBuilder, NotificationProperties properties) {
        this.restClientBuilder = restClientBuilder;
        this.properties = properties;
    }

    protected abstract NotificationProperties.HttpProvider configuration();

    protected NotificationProperties properties() { return properties; }

    @Override
    public String providerName() {
        var config = configuration();
        return config.isEnabled() ? config.getName() : "mock-" + channel().name().toLowerCase();
    }

    @Override
    public ProviderSendResult send(ProviderSendRequest request) {
        var config = configuration();
        if (!config.isEnabled()) {
            if (!properties.isMockEnabled()) {
                throw new ProviderUnavailableException(channel() + "_PROVIDER_DISABLED", channel() + " provider is disabled");
            }
            String messageId = "mock-" + channel().name().toLowerCase() + "-" + UUID.randomUUID();
            log.info("Mock {} sent deliveryId={} messageId={}", channel(), request.deliveryId(), messageId);
            return new ProviderSendResult(providerName(), messageId, "MOCK_ACCEPTED");
        }
        if (!StringUtils.hasText(config.getEndpoint())) {
            throw new ProviderUnavailableException(channel() + "_ENDPOINT_MISSING", channel() + " provider endpoint is missing");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("channel", channel().name());
        payload.put("destination", request.destination());
        payload.put("senderId", config.getSenderId());
        payload.put("subject", request.subject());
        payload.put("body", request.body());
        payload.put("contentType", request.contentType().name());
        payload.put("providerTemplateId", request.providerTemplateId());
        payload.put("variables", request.variables());
        payload.put("metadata", request.metadata());
        payload.put("correlationId", request.correlationId());
        payload.put("clientReference", request.deliveryId().toString());

        try {
            RestClient client = restClientBuilder.clone().build();
            RestClient.RequestBodySpec requestSpec = client.post().uri(config.getEndpoint());
            requestSpec.contentType(MediaType.APPLICATION_JSON);
            requestSpec.accept(MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(config.getApiKey())) {
                requestSpec.header("Authorization", "Bearer " + config.getApiKey());
            }
            HttpProviderResponse response = requestSpec.body(payload).retrieve().body(HttpProviderResponse.class);
            String messageId = response == null || !StringUtils.hasText(response.messageId())
                    ? providerName() + "-" + UUID.randomUUID() : response.messageId();
            String code = response == null || !StringUtils.hasText(response.status()) ? "ACCEPTED" : response.status();
            return new ProviderSendResult(providerName(), messageId, code);
        } catch (RestClientResponseException ex) {
            throw new ProviderUnavailableException(channel() + "_PROVIDER_HTTP_" + ex.getStatusCode().value(),
                    channel() + " provider returned HTTP " + ex.getStatusCode().value(), ex);
        } catch (RestClientException ex) {
            throw new ProviderUnavailableException(channel() + "_PROVIDER_UNREACHABLE", channel() + " provider is unreachable", ex);
        }
    }

    public record HttpProviderResponse(String messageId, String status) { }
}
