package com.tattvamedha.moms.auth.entity;


import com.tattvamedha.moms.auth.entity.enums.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Persistent UserSession record owned by the Auth Service. */
@Entity
@Table(name = "auth_user_sessions", indexes=@Index(name="idx_session_user_status", columnList="user_account_id,status"))
public class UserSession extends BaseEntity {

    @Column(name="user_account_id", nullable=false)
    private UUID userAccountId;

    @Enumerated(EnumType.STRING)
    @Column(name="login_method", nullable=false, length=20)
    private LoginMethod loginMethod;

    @Column(name="device_hash", length=128)
    private String deviceHash;

    @Column(name="ip_address", length=64)
    private String ipAddress;

    @Column(name="user_agent", length=1000)
    private String userAgent;

    @Enumerated(EnumType.STRING)
    @Column(nullable=false, length=20)
    private SessionStatus status = SessionStatus.ACTIVE;

    @Column(name="authenticated_at", nullable=false)
    private Instant authenticatedAt = Instant.now();

    @Column(name="last_activity_at", nullable=false)
    private Instant lastActivityAt = Instant.now();

    @Column(name="expires_at", nullable=false)
    private Instant expiresAt;

    @Column(name="revoked_at")
    private Instant revokedAt;

    @Column(name="revoke_reason", length=500)
    private String revokeReason;

    public UserSession() { }

    public UUID getUserAccountId() { return userAccountId; }
    public void setUserAccountId(UUID userAccountId) { this.userAccountId = userAccountId; }
    public LoginMethod getLoginMethod() { return loginMethod; }
    public void setLoginMethod(LoginMethod loginMethod) { this.loginMethod = loginMethod; }
    public String getDeviceHash() { return deviceHash; }
    public void setDeviceHash(String deviceHash) { this.deviceHash = deviceHash; }
    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    public String getUserAgent() { return userAgent; }
    public void setUserAgent(String userAgent) { this.userAgent = userAgent; }
    public SessionStatus getStatus() { return status; }
    public void setStatus(SessionStatus status) { this.status = status; }
    public Instant getAuthenticatedAt() { return authenticatedAt; }
    public void setAuthenticatedAt(Instant authenticatedAt) { this.authenticatedAt = authenticatedAt; }
    public Instant getLastActivityAt() { return lastActivityAt; }
    public void setLastActivityAt(Instant lastActivityAt) { this.lastActivityAt = lastActivityAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }
    public String getRevokeReason() { return revokeReason; }
    public void setRevokeReason(String revokeReason) { this.revokeReason = revokeReason; }

    public boolean isActiveAt(Instant now) {
        return status == SessionStatus.ACTIVE && expiresAt != null && expiresAt.isAfter(now);
    }

    public void revoke(SessionStatus newStatus, String reason) {
        status = newStatus;
        revokedAt = Instant.now();
        revokeReason = reason;
    }

    public void touch(Instant now) { lastActivityAt = now; }

}
