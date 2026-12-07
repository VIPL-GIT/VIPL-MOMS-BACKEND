package com.tattvamedha.moms.notification.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "moms.notification")
public class NotificationProperties {
    private boolean mockEnabled = true;
    /** LOCAL DEVELOPMENT ONLY: write one-time codes to the log (see LocalCodeLog). Refused in production. */
    private boolean devLogCodes;
    private String defaultLocale = "en-IN";
    private final Dispatcher dispatcher = new Dispatcher();
    private final Retry retry = new Retry();
    private final Providers providers = new Providers();

    public boolean isMockEnabled() { return mockEnabled; }
    public void setMockEnabled(boolean mockEnabled) { this.mockEnabled = mockEnabled; }
    public boolean isDevLogCodes() { return devLogCodes; }
    public void setDevLogCodes(boolean devLogCodes) { this.devLogCodes = devLogCodes; }
    public String getDefaultLocale() { return defaultLocale; }
    public void setDefaultLocale(String defaultLocale) { this.defaultLocale = defaultLocale; }
    public Dispatcher getDispatcher() { return dispatcher; }
    public Retry getRetry() { return retry; }
    public Providers getProviders() { return providers; }

    public static class Dispatcher {
        private int corePoolSize = 4;
        private int maxPoolSize = 12;
        private int queueCapacity = 500;
        private int batchSize = 100;
        private Duration pollInterval = Duration.ofSeconds(5);
        public int getCorePoolSize() { return corePoolSize; }
        public void setCorePoolSize(int corePoolSize) { this.corePoolSize = corePoolSize; }
        public int getMaxPoolSize() { return maxPoolSize; }
        public void setMaxPoolSize(int maxPoolSize) { this.maxPoolSize = maxPoolSize; }
        public int getQueueCapacity() { return queueCapacity; }
        public void setQueueCapacity(int queueCapacity) { this.queueCapacity = queueCapacity; }
        public int getBatchSize() { return batchSize; }
        public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
        public Duration getPollInterval() { return pollInterval; }
        public void setPollInterval(Duration pollInterval) { this.pollInterval = pollInterval; }
    }

    public static class Retry {
        private int maxAttempts = 4;
        private Duration initialDelay = Duration.ofSeconds(30);
        private Duration maxDelay = Duration.ofMinutes(30);
        private double multiplier = 2.0;
        public int getMaxAttempts() { return maxAttempts; }
        public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
        public Duration getInitialDelay() { return initialDelay; }
        public void setInitialDelay(Duration initialDelay) { this.initialDelay = initialDelay; }
        public Duration getMaxDelay() { return maxDelay; }
        public void setMaxDelay(Duration maxDelay) { this.maxDelay = maxDelay; }
        public double getMultiplier() { return multiplier; }
        public void setMultiplier(double multiplier) { this.multiplier = multiplier; }
    }

    public static class Providers {
        private final Email email = new Email();
        private final HttpProvider sms = new HttpProvider();
        private final HttpProvider whatsapp = new HttpProvider();
        private String webhookToken = "change-me-in-production";
        public Email getEmail() { return email; }
        public HttpProvider getSms() { return sms; }
        public HttpProvider getWhatsapp() { return whatsapp; }
        public String getWebhookToken() { return webhookToken; }
        public void setWebhookToken(String webhookToken) { this.webhookToken = webhookToken; }
    }

    public static class Email {
        private boolean enabled;
        private String from = "no-reply@moms.local";
        private String fromName = "MOMS Healthcare";
        /**
         * Which certificate authorities the SMTP TLS connection trusts: {@code jdk} (the JDK's own list only),
         * {@code windows} (the JDK's list plus the Windows certificate store) or {@code auto} (windows on a Windows
         * machine, jdk elsewhere). Certificates are always verified; see SmtpTrustConfigurer.
         */
        private String trustStore = "auto";
        public String getTrustStore() { return trustStore; }
        public void setTrustStore(String trustStore) { this.trustStore = trustStore; }
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getFrom() { return from; }
        public void setFrom(String from) { this.from = from; }
        public String getFromName() { return fromName; }
        public void setFromName(String fromName) { this.fromName = fromName; }
    }

    public static class HttpProvider {
        private boolean enabled;
        private String name = "generic-http";
        private String endpoint;
        private String apiKey;
        private String senderId;
        private Duration connectTimeout = Duration.ofSeconds(5);
        private Duration readTimeout = Duration.ofSeconds(15);
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getEndpoint() { return endpoint; }
        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getSenderId() { return senderId; }
        public void setSenderId(String senderId) { this.senderId = senderId; }
        public Duration getConnectTimeout() { return connectTimeout; }
        public void setConnectTimeout(Duration connectTimeout) { this.connectTimeout = connectTimeout; }
        public Duration getReadTimeout() { return readTimeout; }
        public void setReadTimeout(Duration readTimeout) { this.readTimeout = readTimeout; }
    }
}
