package com.tattvamedha.moms.notification.push;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Firebase Cloud Messaging settings ({@code moms.notification.fcm.*}).
 *
 * <p>Credentials are never configured here. They come from Application Default Credentials: the service-account
 * JSON file named by the {@code GOOGLE_APPLICATION_CREDENTIALS} environment variable (kept outside the source tree and
 * outside every build), or the Google Cloud metadata server when running on Google Cloud.
 */
@ConfigurationProperties(prefix = "moms.notification.fcm")
public class FcmProperties {

    /** Off by default: push deliveries then fail with PUSH_NOT_CONFIGURED and are retried/visible in history. */
    private boolean enabled = false;
    /** Firebase project ID. Optional when the credentials file contains project_id. */
    private String projectId;
    private String sendEndpoint = "https://fcm.googleapis.com";
    private String tokenEndpoint = "https://oauth2.googleapis.com/token";
    private String metadataEndpoint = "http://metadata.google.internal";
    private Duration connectTimeout = Duration.ofSeconds(3);
    private Duration readTimeout = Duration.ofSeconds(10);
    /** Only deep links starting with one of these are sent; anything else is dropped. */
    private String deepLinkPrefixes = "moms://,momsstaff://,/";
    /** Android notification channel per notification type (the app creates the channels with their sounds). */
    private Map<String, String> androidChannels = new LinkedHashMap<>(Map.of(
            "APPOINTMENT_REMINDER", "moms_reminders",
            "EMERGENCY_ALERT", "moms_urgent",
            "STAFF_WORKLIST_ITEM", "moms_worklist",
            "STAFF_TASK_ASSIGNED", "moms_worklist",
            "INVENTORY_ALERT", "moms_worklist"));
    private String defaultAndroidChannel = "moms_general";
    /** iOS sound file name per type (bundled in the app); "default" is the system sound. */
    private Map<String, String> iosSounds = new LinkedHashMap<>(Map.of(
            "EMERGENCY_ALERT", "urgent.caf",
            "APPOINTMENT_REMINDER", "reminder.caf"));
    private String defaultIosSound = "default";

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }
    public String getSendEndpoint() { return sendEndpoint; }
    public void setSendEndpoint(String sendEndpoint) { this.sendEndpoint = sendEndpoint; }
    public String getTokenEndpoint() { return tokenEndpoint; }
    public void setTokenEndpoint(String tokenEndpoint) { this.tokenEndpoint = tokenEndpoint; }
    public String getMetadataEndpoint() { return metadataEndpoint; }
    public void setMetadataEndpoint(String metadataEndpoint) { this.metadataEndpoint = metadataEndpoint; }
    public Duration getConnectTimeout() { return connectTimeout; }
    public void setConnectTimeout(Duration connectTimeout) { this.connectTimeout = connectTimeout; }
    public Duration getReadTimeout() { return readTimeout; }
    public void setReadTimeout(Duration readTimeout) { this.readTimeout = readTimeout; }
    public String getDeepLinkPrefixes() { return deepLinkPrefixes; }
    public void setDeepLinkPrefixes(String deepLinkPrefixes) { this.deepLinkPrefixes = deepLinkPrefixes; }
    public Map<String, String> getAndroidChannels() { return androidChannels; }
    public void setAndroidChannels(Map<String, String> androidChannels) { this.androidChannels = androidChannels; }
    public String getDefaultAndroidChannel() { return defaultAndroidChannel; }
    public void setDefaultAndroidChannel(String defaultAndroidChannel) { this.defaultAndroidChannel = defaultAndroidChannel; }
    public Map<String, String> getIosSounds() { return iosSounds; }
    public void setIosSounds(Map<String, String> iosSounds) { this.iosSounds = iosSounds; }
    public String getDefaultIosSound() { return defaultIosSound; }
    public void setDefaultIosSound(String defaultIosSound) { this.defaultIosSound = defaultIosSound; }
}
