package com.tattvamedha.moms.notification.push;

import com.tattvamedha.moms.notification.repository.DeviceTokenRepository;
import com.tattvamedha.moms.notification.service.DeviceTokenService;
import java.net.http.HttpClient;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;

/** Wires the PUSH channel. With {@code moms.notification.fcm.enabled=false} pushes fail fast as PUSH_NOT_CONFIGURED. */
@Configuration
@EnableConfigurationProperties(FcmProperties.class)
public class PushConfig {

    private static final Logger log = LoggerFactory.getLogger(PushConfig.class);

    @Bean
    GoogleAccessTokenProvider googleAccessTokenProvider(FcmProperties properties, ObjectMapper json) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(properties.getConnectTimeout()).build();
        return new GoogleAccessTokenProvider(properties, http, json, Clock.systemUTC(), System::getenv);
    }

    @Bean
    FcmClient fcmClient(FcmProperties properties, GoogleAccessTokenProvider credentials, ObjectMapper json) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(properties.getConnectTimeout()).build();
        return new FcmClient(properties, credentials, http, json);
    }

    @Bean
    FcmPushProvider fcmPushProvider(FcmProperties properties, FcmClient client, DeviceTokenRepository tokens,
                                    DeviceTokenService deviceTokens, JdbcTemplate jdbc, GoogleAccessTokenProvider credentials) {
        if (properties.isEnabled()) {
            String path = System.getenv("GOOGLE_APPLICATION_CREDENTIALS");
            log.info("Push enabled via FCM HTTP v1 credentials={}", path == null || path.isBlank()
                    ? "Google Cloud metadata server" : "GOOGLE_APPLICATION_CREDENTIALS");
        } else {
            log.info("Push disabled (moms.notification.fcm.enabled=false); PUSH deliveries fail as PUSH_NOT_CONFIGURED");
        }
        return new FcmPushProvider(properties, client, tokens, deviceTokens, jdbc);
    }
}
