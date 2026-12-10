package com.tattvamedha.moms.telemedicine.config;

import com.tattvamedha.moms.telemedicine.entity.enums.VideoProviderType;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code moms.telemedicine.*} settings. See application.yml for the environment variables. */
@ConfigurationProperties(prefix = "moms.telemedicine")
public record TelemedicineProperties(VideoProviderType provider, Jitsi jitsi, Integer patientEarlyJoinMinutes,
                                     String patientJoinLink) {

    public TelemedicineProperties {
        provider = provider == null ? VideoProviderType.JITSI : provider;
        jitsi = jitsi == null ? new Jitsi(null, null, null, null) : jitsi;
        patientEarlyJoinMinutes = patientEarlyJoinMinutes == null ? 15 : Math.max(0, Math.min(120, patientEarlyJoinMinutes));
        patientJoinLink = patientJoinLink == null || patientJoinLink.isBlank() ? "/patient/teleconsult/{sessionId}" : patientJoinLink;
    }

    public record Jitsi(String baseUrl, String appId, String appSecret, Integer tokenMinutes) {
        public Jitsi {
            baseUrl = baseUrl == null || baseUrl.isBlank() ? "https://localhost:8443" : baseUrl.replaceAll("/+$", "");
            appId = appId == null || appId.isBlank() ? "moms" : appId;
            appSecret = appSecret == null ? "" : appSecret;
            tokenMinutes = tokenMinutes == null ? 120 : Math.max(5, Math.min(24 * 60, tokenMinutes));
        }

        public boolean tokenAuth() {
            return !appSecret.isBlank();
        }
    }

    public String patientJoinLink(java.util.UUID sessionId) {
        return patientJoinLink.replace("{sessionId}", sessionId.toString());
    }
}
