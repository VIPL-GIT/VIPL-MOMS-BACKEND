package com.tattvamedha.moms.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** An FCM registration token of one signed-in device (MOMS Patient, MOMS Staff or the web portal). */
@Entity
@Table(name = "notification_device_tokens")
public class DeviceToken extends AuditableEntity {

    @Column(name = "tenant_id") private UUID tenantId;
    @Column(name = "hospital_id") private UUID hospitalId;
    @Column(name = "user_id", nullable = false) private UUID userId;
    /** Sign-in session that registered the device: "log out other devices" keeps the current one. */
    @Column(name = "session_id") private UUID sessionId;
    @Column(nullable = false, length = 20) private String app;
    @Column(nullable = false, length = 20) private String platform;
    @Column(nullable = false, length = 4096) private String token;
    @Column(name = "token_hash", nullable = false, length = 64) private String tokenHash;
    @Column(name = "device_id", length = 200) private String deviceId;
    @Column(name = "device_name", length = 200) private String deviceName;
    @Column(name = "app_version", length = 50) private String appVersion;
    @Column(length = 20) private String locale;
    @Column(nullable = false, length = 20) private String status;
    @Column(name = "last_seen_at", nullable = false) private Instant lastSeenAt;
    @Column(name = "revoked_at") private Instant revokedAt;
    @Column(name = "revoked_reason", length = 60) private String revokedReason;

    public UUID getTenantId() { return tenantId; }
    public void setTenantId(UUID tenantId) { this.tenantId = tenantId; }
    public UUID getHospitalId() { return hospitalId; }
    public void setHospitalId(UUID hospitalId) { this.hospitalId = hospitalId; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }
    public UUID getSessionId() { return sessionId; }
    public void setSessionId(UUID sessionId) { this.sessionId = sessionId; }
    public String getApp() { return app; }
    public void setApp(String app) { this.app = app; }
    public String getPlatform() { return platform; }
    public void setPlatform(String platform) { this.platform = platform; }
    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
    public String getDeviceId() { return deviceId; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    public String getDeviceName() { return deviceName; }
    public void setDeviceName(String deviceName) { this.deviceName = deviceName; }
    public String getAppVersion() { return appVersion; }
    public void setAppVersion(String appVersion) { this.appVersion = appVersion; }
    public String getLocale() { return locale; }
    public void setLocale(String locale) { this.locale = locale; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }
    public String getRevokedReason() { return revokedReason; }
    public void setRevokedReason(String revokedReason) { this.revokedReason = revokedReason; }
}
